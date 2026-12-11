package com.sublunar.amp.source.qobuz

import com.sublunar.amp.data.Album
import com.sublunar.amp.data.CatalogueArtist
import com.sublunar.amp.data.CatalogueFilter
import com.sublunar.amp.data.CatalogueHit
import com.sublunar.amp.data.CatalogueLabel
import com.sublunar.amp.data.CatalogueProfile
import com.sublunar.amp.data.CatalogueSection
import com.sublunar.amp.data.Track
import com.sublunar.amp.source.serverJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

// Qobuz's catalogue as its web player reads it: catalog/search for search, and
// artist/page, a newer and differently shaped answer, for an artist's page.

@Serializable
internal data class QobuzSearch(
    val albums: QobuzPage<QobuzAlbum>? = null,
    val tracks: QobuzPage<QobuzTrack>? = null,
    val artists: QobuzPage<QobuzArtist>? = null,
    val playlists: QobuzPage<QobuzPlaylist>? = null,
    /** Qobuz's own Top Results: a mix of the kinds, each item saying which it is. */
    @SerialName("most_popular") val mostPopular: QobuzPage<QobuzPopular>? = null,
)

@Serializable
internal data class QobuzPopular(val type: String = "", val content: JsonObject? = null)

@Serializable
internal data class QobuzName(val display: String? = null)

@Serializable
internal data class QobuzPortrait(val hash: String? = null, val format: String? = null)

@Serializable
internal data class QobuzArtistImages(val portrait: QobuzPortrait? = null)

@Serializable
internal data class QobuzRights(val streamable: Boolean = false, val sampleable: Boolean = false)

@Serializable
internal data class QobuzDates(val original: String? = null)

@Serializable
internal data class QobuzPageArtist(val id: Long = 0, val name: QobuzName? = null)

/** An artist as label pages list them: a plain name, and what they did on the record. */
@Serializable
internal data class QobuzRoleArtist(val id: Long = 0, val name: String? = null, val roles: List<String> = emptyList())

private fun List<QobuzRoleArtist>.main(): String? = (firstOrNull { "main-artist" in it.roles } ?: firstOrNull())?.name

@Serializable
internal data class QobuzPageAlbum(
    val id: String = "",
    val title: String = "",
    val version: String? = null,
    val image: QobuzImage? = null,
    val artist: QobuzPageArtist? = null,
    val artists: List<QobuzRoleArtist> = emptyList(),
    val dates: QobuzDates? = null,
    val rights: QobuzRights? = null,
    @SerialName("tracks_count") val tracksCount: Int = 0,
    @SerialName("track_count") val trackCount: Int = 0,
    val duration: Long = 0,
    val genre: QobuzGenre? = null,
)

@Serializable
internal data class QobuzPageTrack(
    val id: Long = 0,
    val title: String = "",
    val version: String? = null,
    val duration: Long = 0,
    val artist: QobuzPageArtist? = null,
    val artists: List<QobuzRoleArtist> = emptyList(),
    val album: QobuzPageAlbum? = null,
    val rights: QobuzRights? = null,
)

/** One of a label page's release lists: "all" is the label's, newest first. */
@Serializable
internal data class QobuzLabelSection(val id: String = "", val data: QobuzReleaseList? = null)

@Serializable
internal data class QobuzLabelPage(
    val id: Long = 0,
    val name: String? = null,
    @SerialName("top_tracks") val topTracks: List<QobuzPageTrack> = emptyList(),
    val releases: List<QobuzLabelSection> = emptyList(),
)

@Serializable
internal data class QobuzReleaseSection(
    val type: String = "",
    @SerialName("has_more") val hasMore: Boolean = false,
    val items: List<QobuzPageAlbum> = emptyList(),
)

@Serializable
internal data class QobuzArtistPage(
    val id: Long = 0,
    val name: QobuzName? = null,
    val images: QobuzArtistImages? = null,
    @SerialName("top_tracks") val topTracks: List<QobuzPageTrack> = emptyList(),
    val releases: List<QobuzReleaseSection> = emptyList(),
)

@Serializable
internal data class QobuzReleaseList(
    @SerialName("has_more") val hasMore: Boolean = false,
    val items: List<QobuzPageAlbum> = emptyList(),
)

/** The artist page's sections, in the web player's words; the rest (purchase only, critics' picks, upcoming) left out. */
internal val RELEASE_SECTIONS = mapOf(
    "album" to "Albums",
    "epSingle" to "EPs & Singles",
    "live" to "Live",
    "compilation" to "Compilations",
    "other" to "Other",
)

private val SEARCH_TYPES = mapOf(
    CatalogueFilter.ARTISTS to "artists",
    CatalogueFilter.RELEASES to "albums",
    CatalogueFilter.TRACKS to "tracks",
    CatalogueFilter.PLAYLISTS to "playlists",
)

internal fun searchType(filter: CatalogueFilter): String? = SEARCH_TYPES[filter]

/** What Qobuz streams, whole or as a preview; the rest is left out, as Qobuz's own apps do. */
private fun QobuzAlbum.listed() = streamable

private fun QobuzPageAlbum.listed() = rights?.streamable != false

internal fun QobuzArtist.toCatalogueArtist() = CatalogueArtist(id.toString(), name.orEmpty(), image?.large)

/** The hits for [filter], and how many the whole search has. */
internal fun QobuzSearch.toHits(filter: CatalogueFilter, userId: String): Pair<List<CatalogueHit>, Int> {
    fun artists(page: QobuzPage<QobuzArtist>?) =
        page?.items.orEmpty().map { CatalogueHit.OfArtist(it.toCatalogueArtist()) }
    fun releases(page: QobuzPage<QobuzAlbum>?) =
        page?.items.orEmpty().filter { it.listed() }.map { CatalogueHit.OfRelease(it.toAlbum(liked = false)) }
    fun tracks(page: QobuzPage<QobuzTrack>?) =
        page?.items.orEmpty().filter { it.playable }.map { CatalogueHit.OfTrack(it.toTrack()) }
    fun playlists(page: QobuzPage<QobuzPlaylist>?) =
        page?.items.orEmpty().map { CatalogueHit.OfPlaylist(it.toPlaylist(userId), it.owner?.name.orEmpty()) }
    return when (filter) {
        CatalogueFilter.ARTISTS -> artists(artists) to (artists?.total ?: 0)
        CatalogueFilter.RELEASES -> releases(albums) to (albums?.total ?: 0)
        CatalogueFilter.TRACKS -> tracks(tracks) to (tracks?.total ?: 0)
        CatalogueFilter.PLAYLISTS -> playlists(playlists) to (playlists?.total ?: 0)
        CatalogueFilter.TOP -> {
            // One page: the top is the top. Each item read as the kind it says it is.
            val hits = mostPopular?.items.orEmpty().flatMap { item ->
                val content = item.content ?: return@flatMap emptyList()
                runCatching {
                    when (item.type) {
                        "artists" -> artists(QobuzPage(listOf(serverJson.decodeFromJsonElement(QobuzArtist.serializer(), content))))
                        "albums" -> releases(QobuzPage(listOf(serverJson.decodeFromJsonElement(QobuzAlbum.serializer(), content))))
                        "tracks" -> tracks(QobuzPage(listOf(serverJson.decodeFromJsonElement(QobuzTrack.serializer(), content))))
                        "playlists" -> playlists(QobuzPage(listOf(serverJson.decodeFromJsonElement(QobuzPlaylist.serializer(), content))))
                        else -> emptyList()
                    }
                }.getOrDefault(emptyList())
            }.distinctBy { it.key }
            hits to hits.size
        }
    }
}

internal fun QobuzPageAlbum.toAlbum(): Album = Album(
    id = id,
    title = titled(title, version),
    artist = artist?.name?.display ?: artists.main().orEmpty(),
    coverArtId = image?.large ?: image?.small ?: image?.thumbnail,
    durationMs = duration * 1000,
    songCount = tracksCount.takeIf { it > 0 } ?: trackCount,
    year = dates?.original?.take(4)?.toIntOrNull(),
    genre = genre?.name.orEmpty(),
)

private fun QobuzPageTrack.toTrack(): Track {
    val artistName = artist?.name?.display ?: artists.main().orEmpty()
    val name = titled(title, version)
    return Track(
        id = id.toString(),
        title = if (rights?.streamable != false) name else "$name$PREVIEW_MARK",
        artist = artistName,
        album = album?.let { titled(it.title, it.version) }.orEmpty(),
        albumArtist = album?.artist?.name?.display ?: album?.artists?.main() ?: artistName,
        albumId = album?.id?.ifBlank { null },
        coverArtId = album?.image?.let { it.large ?: it.small ?: it.thumbnail },
        durationMs = duration * 1000,
        trackNumber = null,
        discNumber = null,
        year = album?.dates?.original?.take(4)?.toIntOrNull(),
        playCount = 0,
        lastPlayedMs = 0,
        genre = album?.genre?.name.orEmpty(),
        codec = "flac",
    )
}

/**
 * The page, with [whole] standing in for each section artist/page cut short:
 * that section read in full from the artist's release list.
 */
internal fun QobuzArtistPage.toPage(whole: Map<String, List<QobuzPageAlbum>>, similar: List<CatalogueArtist>): CatalogueProfile {
    val sections = releases.mapNotNull { section ->
        val title = RELEASE_SECTIONS[section.type] ?: return@mapNotNull null
        val albums = (whole[section.type]?.takeIf { it.isNotEmpty() } ?: section.items)
            .filter { it.listed() }
            .distinctBy { it.id }
            .map { it.toAlbum() }
        if (albums.isEmpty()) null else CatalogueSection(title, albums)
    }
    return CatalogueProfile(
        name = name?.display.orEmpty(),
        topTracks = topTracks.filter { it.rights?.let { r -> r.streamable || r.sampleable } != false }.map { it.toTrack() },
        sections = sections,
        similar = similar,
    )
}

/** The label's page, its releases [all] as the release list has them, or as the page gave them. */
internal fun QobuzLabelPage.toPage(all: List<QobuzPageAlbum>): CatalogueProfile {
    val releases = all.ifEmpty { releases.firstOrNull { it.id == "all" }?.data?.items.orEmpty() }
        .filter { it.listed() }
        .distinctBy { it.id }
        .map { it.toAlbum() }
    return CatalogueProfile(
        name = name.orEmpty(),
        topTracks = topTracks.filter { it.rights?.let { r -> r.streamable || r.sampleable } != false }.map { it.toTrack() },
        sections = if (releases.isEmpty()) emptyList() else listOf(CatalogueSection("Releases", releases)),
    )
}

/** The releases Qobuz streams, as albums. */
internal fun QobuzReleaseList.toAlbums(): List<Album> = items.filter { it.listed() }.distinctBy { it.id }.map { it.toAlbum() }

internal fun QobuzLabel.toCatalogueLabel() = CatalogueLabel(id.toString(), name.orEmpty())
