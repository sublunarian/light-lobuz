package com.sublunar.lobuz.source.qobuz

import com.sublunar.lobuz.log.Log
import com.sublunar.lobuz.log.logName
import com.sublunar.lobuz.source.serverJson
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer

/**
 * Play reports Qobuz didn't get, kept in the app's files and sent again, oldest
 * first, before the next report goes or when the library next syncs: a play
 * heard with no signal still counts. One Qobuz turns down is dropped, as
 * sending it again would get the same answer. While nothing waits, a report
 * goes straight out and the file isn't touched.
 */
internal object QobuzOutbox {

    /** A report as it is sent: its path and its form or JSON body, for the account that heard it. */
    @Serializable
    data class Pending(
        val userId: String,
        val path: String,
        val form: String? = null,
        val json: String? = null,
        val atMs: Long,
    )

    private var file: File? = null
    private val lock = Mutex()
    private var waiting: MutableList<Pending>? = null

    /** Read again from the file when next needed: it holds everything not yet sent. */
    fun attach(filesDir: File) {
        file = File(filesDir, "qobuz-reports.json")
        waiting = null
    }

    /** Send [report] through [deliver], after any still waiting for its account; kept if it can't go now. */
    suspend fun send(report: Pending, deliver: suspend (Pending) -> Unit) = lock.withLock {
        val queue = load()
        if (queue.none { it.userId == report.userId }) {
            when (attempt(report, deliver, keepOnCancel = queue)) {
                Outcome.LATER -> {
                    queue += report
                    save(queue)
                    Log.i(TAG, "Qobuz play report kept to send later (${queue.size} waiting)")
                }
                else -> Unit
            }
        } else {
            queue += report
            flushLocked(queue, report.userId, deliver)
        }
    }

    /** Send what waits for [userId]'s account, oldest first, stopping at the first that still can't go. */
    suspend fun flush(userId: String, deliver: suspend (Pending) -> Unit) = lock.withLock {
        val queue = load()
        if (queue.any { it.userId == userId }) flushLocked(queue, userId, deliver)
    }

    private suspend fun flushLocked(queue: MutableList<Pending>, userId: String, deliver: suspend (Pending) -> Unit) {
        val now = System.currentTimeMillis()
        queue.removeAll { now - it.atMs > KEPT_FOR_MS }
        val before = queue.size
        try {
            for (report in queue.filter { it.userId == userId }) {
                if (attempt(report, deliver, keepOnCancel = null) == Outcome.LATER) break
                queue.remove(report)
            }
        } finally {
            while (queue.size > KEPT_MAX) queue.removeAt(0)
            save(queue)
            if (before != queue.size) Log.i(TAG, "Qobuz play reports sent from the backlog: ${before - queue.size}, ${queue.size} waiting")
        }
    }

    private enum class Outcome { SENT, REFUSED, LATER }

    /** [report] sent once; a cancelled first try lands in [keepOnCancel], so leaving mid-send loses nothing. */
    private suspend fun attempt(report: Pending, deliver: suspend (Pending) -> Unit, keepOnCancel: MutableList<Pending>?): Outcome =
        try {
            deliver(report)
            Outcome.SENT
        } catch (e: CancellationException) {
            keepOnCancel?.let {
                it += report
                save(it)
            }
            throw e
        } catch (e: QobuzException) {
            if (refused(e.status)) {
                Log.w(TAG, "Qobuz turned a play report down, dropped: ${e.status}")
                Outcome.REFUSED
            } else {
                Outcome.LATER
            }
        } catch (e: Exception) {
            Log.i(TAG, "Qobuz play report not sent: ${e.logName()}")
            Outcome.LATER
        }

    /** A no that sending again won't change: not a sign-in that ran out (401), nor too many at once (429). */
    private fun refused(status: Int?) = status != null && status in 400..499 && status != 401 && status != 429

    private fun load(): MutableList<Pending> = waiting ?: runCatching {
        file?.takeIf { it.exists() }?.readText()?.let { serverJson.decodeFromString(ListSerializer(Pending.serializer()), it) }
    }.getOrNull().orEmpty().toMutableList().also { waiting = it }

    private fun save(queue: List<Pending>) {
        val target = file ?: return
        runCatching {
            if (queue.isEmpty()) target.delete() else target.writeText(serverJson.encodeToString(ListSerializer(Pending.serializer()), queue))
        }.onFailure { Log.w(TAG, "play reports not kept: ${it.logName()}") }
    }

    private const val TAG = "LobuzSession"
    private const val KEPT_FOR_MS = 7 * 24 * 60 * 60_000L
    private const val KEPT_MAX = 500
}
