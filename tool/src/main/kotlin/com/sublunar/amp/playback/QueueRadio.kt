package com.sublunar.amp.playback

import com.sublunar.amp.data.RepeatMode
import com.sublunar.amp.data.Track
import com.sublunar.amp.log.Log
import com.sublunar.amp.log.logName
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Keeps the music going once a queue runs out, as Qobuz's apps do: when the
 * queue's last song starts playing, songs like its last few are added after
 * it, so playback runs on into them with no gap. Not under repeat, which never
 * runs out. Asked once per queue, so a radio with nothing to offer isn't
 * asked again until the queue changes; not at all after Clear Queue, which
 * means the song playing is the last (see [end]).
 */
internal class QueueRadio(
    private val scope: CoroutineScope,
    private val queue: StateFlow<List<Track>>,
    private val index: StateFlow<Int>,
    private val isPlaying: StateFlow<Boolean>,
    private val repeatMode: StateFlow<RepeatMode>,
    /** The setting is on, the source has a radio, and it may stream now. */
    private val allowed: () -> Boolean,
    private val find: suspend (List<Track>) -> List<Track>,
    /** Main only, as every queue edit is. */
    private val append: (List<Track>) -> Unit,
) {
    private var askedFor: List<Track>? = null

    /** Set by Clear Queue: the queue ends with the song playing, nothing after it, until another starts. */
    private var ended = false

    /** Nothing follows the song playing, a radio's songs included, until [resume]. */
    fun end() {
        ended = true
    }

    /** A new queue or a radio started: it runs on again once it runs out. */
    fun resume() {
        ended = false
    }

    fun follow(bound: Job) {
        scope.launch(bound + Dispatchers.Main) {
            combine(queue, index, isPlaying, repeatMode) { q, i, playing, repeat ->
                q.takeIf { playing && repeat == RepeatMode.OFF && q.isNotEmpty() && i == q.lastIndex }
            }.collect { q -> if (q != null && q !== askedFor && !ended && allowed()) ask(q, bound) }
        }
    }

    private fun ask(q: List<Track>, bound: Job) {
        askedFor = q
        scope.launch(bound + Dispatchers.Main) {
            val radio = try {
                withContext(Dispatchers.IO) { find(q) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "radio after the queue not found: ${e.logName()}")
                emptyList()
            }
            // The queue changed while it asked: what was found follows a queue no longer playing.
            if (radio.isEmpty() || queue.value !== q || ended) return@launch
            Log.i(TAG, "radio after the queue: ${radio.size} songs added")
            append(radio)
        }
    }

    private companion object {
        const val TAG = "AmpPlayer"
    }
}
