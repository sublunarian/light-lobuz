package com.sublunar.amp.source.qobuz

import com.sublunar.amp.data.Track
import com.sublunar.amp.log.Log
import com.sublunar.amp.log.logName
import com.sublunar.amp.source.serverJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import java.io.File

/**
 * The account's library as last read, kept in the app's files: the library
 * pages open on it at once, as Qobuz's own apps do, while a fresh read is
 * asked for behind them, and only for the parts Qobuz's own record of the
 * last change ([QobuzStamps]) says changed. Also what this phone has played,
 * for the lists sorted by Recently Played, and the pictures Qobuz leaves out
 * of the library's own answers. One account's each; gone with its sign-in.
 */
internal object QobuzLibraryStore {
    private var dir: File? = null
    private val lock = Mutex()

    @Volatile
    private var held: Pair<String, QobuzLibrarySnapshot>? = null

    fun attach(filesDir: File) {
        dir = filesDir
    }

    /** [userId]'s library as last kept, or null where none is. Read from the disk once. */
    suspend fun load(userId: String): QobuzLibrarySnapshot? {
        held?.takeIf { it.first == userId }?.let { return it.second }
        return lock.withLock {
            held?.takeIf { it.first == userId }?.second ?: withContext(Dispatchers.IO) {
                runCatching {
                    fileFor(userId)?.takeIf { it.exists() }?.readText()
                        ?.let { serverJson.decodeFromString<QobuzLibrarySnapshot>(it) }
                }.onFailure { Log.w(TAG, "library copy unread: ${it.logName()}") }.getOrNull()
            }?.also { held = userId to it }
        }
    }

    /** [change] applied to what is kept for [userId], and written out. */
    suspend fun update(userId: String, change: (QobuzLibrarySnapshot) -> QobuzLibrarySnapshot) {
        val before = load(userId) ?: QobuzLibrarySnapshot()
        lock.withLock {
            val now = change(held?.takeIf { it.first == userId }?.second ?: before)
            held = userId to now
            withContext(Dispatchers.IO) {
                val file = fileFor(userId) ?: return@withContext
                runCatching {
                    // Whole or not at all: a file cut short by a kill would be no library.
                    val partial = File(file.parentFile, "${file.name}.part")
                    partial.writeText(serverJson.encodeToString(QobuzLibrarySnapshot.serializer(), now))
                    if (!partial.renameTo(file)) partial.delete()
                }.onFailure { Log.w(TAG, "library copy not kept: ${it.logName()}") }
            }
        }
    }

    /** [track] began to play: it, its release and its artists, by when. */
    suspend fun notePlayed(userId: String, track: Track) {
        val at = System.currentTimeMillis()
        val keys = listOfNotNull(
            "tr-${track.id}",
            track.albumId?.let { "al-$it" },
            artistKey(track.artist),
            artistKey(track.albumArtist),
        )
        update(userId) { it.copy(played = it.played + keys.associateWith { at }) }
    }

    /** Signed out: the library kept for [userId] goes with the sign-in. */
    fun forget(userId: String) {
        held = held?.takeIf { it.first != userId }
        fileFor(userId)?.delete()
    }

    /** How an artist's plays are kept: by name, as the songs played credit them. */
    fun artistKey(name: String): String? = name.trim().lowercase().takeIf { it.isNotEmpty() }?.let { "an-$it" }

    private fun fileFor(userId: String): File? =
        userId.takeIf { it.isNotBlank() && it.all(Char::isLetterOrDigit) }?.let { id -> dir?.let { File(it, "qobuz-library-$id.json") } }

    private const val TAG = "AmpSync"
}

/** What [QobuzLibraryStore] keeps of one account. Null where it was never read. */
@Serializable
internal data class QobuzLibrarySnapshot(
    val albums: List<QobuzAlbum>? = null,
    val tracks: List<QobuzTrack>? = null,
    val artists: List<QobuzArtist>? = null,
    val labels: List<QobuzLabel>? = null,
    val playlists: List<QobuzPlaylist>? = null,
    val purchasedAlbums: List<QobuzAlbum>? = null,
    val purchasedTracks: List<QobuzTrack>? = null,
    /** Qobuz's times of the last change to each part, as they were when the parts above were read. */
    val stamps: QobuzStamps? = null,
    /** Artists' photos the library's answers left out, by artist id: blank where Qobuz has none. */
    val artistImages: Map<String, String> = emptyMap(),
    /** Labels' pictures, by label id: blank where Qobuz has none. */
    val labelImages: Map<String, String> = emptyMap(),
    /** When each song, release and artist last began to play on this phone — see [QobuzLibraryStore.notePlayed]. */
    val played: Map<String, Long> = emptyMap(),
)

/** user/lastUpdate: when each part of the account's library last changed, in seconds. */
@Serializable
internal data class QobuzStamps(
    @SerialName("favorite_album") val albums: Long? = null,
    @SerialName("favorite_track") val tracks: Long? = null,
    @SerialName("favorite_artist") val artists: Long? = null,
    @SerialName("favorite_label") val labels: Long? = null,
    @SerialName("playlist") val playlists: Long? = null,
    @SerialName("purchase") val purchases: Long? = null,
)

@Serializable
internal data class QobuzLastUpdate(@SerialName("last_update") val lastUpdate: QobuzStamps? = null)

/** One of artist/getImage's answers. */
@Serializable
internal data class QobuzArtistImage(val id: Long = 0, val hash: String? = null, val format: String? = null)

@Serializable
internal data class QobuzLabelList(val labels: QobuzPage<QobuzLabelInfo>? = null)

/** A label as label/getList names it, its picture an address. */
@Serializable
internal data class QobuzLabelInfo(val id: Long = 0, val name: String? = null, val image: kotlinx.serialization.json.JsonElement? = null)

/** label/getList's picture: an address, or Qobuz's sizes of one. */
internal fun QobuzLabelInfo.imageUrl(): String? = when (val i = image) {
    is kotlinx.serialization.json.JsonPrimitive -> i.content.takeIf { i.isString }
    is kotlinx.serialization.json.JsonObject -> listOf("large", "thumbnail", "small").firstNotNullOfOrNull { size ->
        (i[size] as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content
    }
    else -> null
}?.takeIf { it.startsWith("https://") }
