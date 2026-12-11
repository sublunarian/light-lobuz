package com.sublunar.amp.data

import com.sublunar.amp.log.Log
import com.sublunar.amp.log.logName
import com.sublunar.amp.source.serverJson
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.ListSerializer
import java.io.File

/** What a catalogue search lists, in the filter row's order and under Qobuz's names. */
enum class CatalogueFilter(val label: String) {
    TOP("Top Results"),
    ARTISTS("Artists"),
    RELEASES("Releases"),
    TRACKS("Tracks"),
    PLAYLISTS("Playlists"),
}

/** An artist as a catalogue knows them: by id, where the library's artists are names. */
data class CatalogueArtist(val id: String, val name: String, val imageId: String?)

/** One row of catalogue results. [key] is unique within one result list. */
sealed interface CatalogueHit {
    val key: String

    data class OfArtist(val artist: CatalogueArtist) : CatalogueHit {
        override val key: String get() = "ar-${artist.id}"
    }

    data class OfRelease(val album: Album) : CatalogueHit {
        override val key: String get() = "al-${album.id}"
    }

    data class OfTrack(val track: Track) : CatalogueHit {
        override val key: String get() = "tr-${track.id}"
    }

    data class OfPlaylist(val playlist: Playlist, val owner: String) : CatalogueHit {
        override val key: String get() = "pl-${playlist.id}"
    }
}

/** A page of results, and where the next starts; null when this was the last. */
class CataloguePage(val hits: List<CatalogueHit>, val next: Int?)

/** An artist's page: their most played tracks, then their releases in the catalogue's sections. */
class CatalogueArtistPage(
    val artist: CatalogueArtist,
    val topTracks: List<Track>,
    val sections: List<CatalogueSection>,
)

class CatalogueSection(val title: String, val albums: List<Album>)

/**
 * A server with a catalogue beyond the account's library: what search finds,
 * and the pages it leads to. The library stays the account's own favorites.
 */
interface CatalogueServer {
    suspend fun searchCatalogue(query: String, filter: CatalogueFilter, offset: Int): CataloguePage

    /** An album's record when it isn't in the library: the album page's card. */
    suspend fun catalogueAlbum(id: String): Album?

    suspend fun catalogueArtist(id: String): CatalogueArtistPage
}

/**
 * What the catalogue has shown, for the pages that otherwise read the library:
 * albums met in results, so an album page has its card; and the queue's songs,
 * kept on the phone, so a queue of songs from outside the library comes back
 * after a restart (the saved queue is ids, restored against the library).
 */
object Catalogue {

    private val albums = object : LinkedHashMap<String, Album>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Album>?) = size > ALBUMS_KEPT
    }

    fun album(id: String): Album? = synchronized(albums) { albums[id] }

    fun keep(found: Collection<Album>) {
        if (found.isEmpty()) return
        synchronized(albums) { found.forEach { albums[it.id] = it } }
    }

    private var file: File? = null
    @Volatile private var queue: List<Track>? = null
    private var queueIds: List<String> = emptyList()

    fun attach(filesDir: File) {
        file = File(filesDir, "catalogue-queue.json")
    }

    /** The queue's songs as last kept — read once, off the main thread. */
    suspend fun queueTracks(): List<Track> = queue ?: withContext(Dispatchers.IO) {
        val read = runCatching {
            file?.takeIf { it.exists() }?.readText()?.let { serverJson.decodeFromString(ListSerializer(KeptTrack.serializer()), it) }
        }.onFailure { Log.w("AmpLife", "catalogue queue unread: ${it.logName()}") }
            .getOrNull().orEmpty().map { it.toTrack() }
        queueIds = read.map { it.id }
        queue = read
        read
    }

    /** Keep [tracks], the saved slice of the queue, when they differ from what is kept. */
    suspend fun keepQueue(tracks: List<Track>) {
        val ids = tracks.map { it.id }
        if (ids == queueIds) return
        queueIds = ids
        queue = tracks
        withContext(Dispatchers.IO) {
            runCatching {
                file?.writeText(serverJson.encodeToString(ListSerializer(KeptTrack.serializer()), tracks.map(::KeptTrack)))
            }.onFailure { Log.w("AmpLife", "catalogue queue not kept: ${it.logName()}") }
        }
    }

    private const val ALBUMS_KEPT = 500
}

/** A queued song as kept on the phone: what playing it and showing it need. */
@Serializable
private data class KeptTrack(
    val id: String,
    val title: String,
    val artist: String,
    val album: String,
    val albumArtist: String,
    val albumId: String? = null,
    val coverArtId: String? = null,
    val durationMs: Long = 0,
    val trackNumber: Int? = null,
    val discNumber: Int? = null,
    val year: Int? = null,
    val genre: String = "",
    val composer: String = "",
    val codec: String = "",
) {
    constructor(t: Track) : this(
        t.id, t.title, t.artist, t.album, t.albumArtist, t.albumId, t.coverArtId, t.durationMs,
        t.trackNumber, t.discNumber, t.year, t.genre, t.composer, t.codec,
    )

    fun toTrack() = Track(
        id = id,
        title = title,
        artist = artist,
        album = album,
        albumArtist = albumArtist,
        albumId = albumId,
        coverArtId = coverArtId,
        durationMs = durationMs,
        trackNumber = trackNumber,
        discNumber = discNumber,
        year = year,
        playCount = 0,
        lastPlayedMs = 0,
        genre = genre,
        composer = composer,
        codec = codec,
    )
}
