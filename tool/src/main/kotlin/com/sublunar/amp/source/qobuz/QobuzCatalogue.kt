package com.sublunar.amp.source.qobuz

import com.sublunar.amp.data.CatalogueReleaseInfo
import com.sublunar.amp.data.Album
import com.sublunar.amp.data.CatalogueArtist
import com.sublunar.amp.data.CatalogueFilter
import com.sublunar.amp.data.CatalogueHit
import com.sublunar.amp.data.CatalogueLabel
import com.sublunar.amp.data.CatalogueProfile
import com.sublunar.amp.data.CatalogueSection
import com.sublunar.amp.data.Playlist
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
    val description: String? = null,
    /** An address, as the web player reads it; any other shape is no picture. */
    val image: kotlinx.serialization.json.JsonElement? = null,
    // Read apart, leniently: a shape not foreseen costs the section, not the page.
    val playlists: kotlinx.serialization.json.JsonElement? = null,
    @SerialName("top_artists") val topArtists: kotlinx.serialization.json.JsonElement? = null,
    // About's facts, read leniently as the sections are.
    @SerialName("foundation_year") val foundationYear: kotlinx.serialization.json.JsonElement? = null,
    @SerialName("geographic_origin") val geographicOrigin: kotlinx.serialization.json.JsonElement? = null,
    val founders: kotlinx.serialization.json.JsonElement? = null,
    val styles: kotlinx.serialization.json.JsonElement? = null,
)

/** A label's facts, those it has: its year, where it is from, who founded it, its genres. */
private fun QobuzLabelPage.facts(): List<Pair<String, String>> {
    fun text(element: kotlinx.serialization.json.JsonElement?): String? =
        (element as? kotlinx.serialization.json.JsonPrimitive)?.takeUnless { it is kotlinx.serialization.json.JsonNull }
            ?.content?.trim()?.takeIf { it.isNotEmpty() && it != "0" }
    fun names(element: kotlinx.serialization.json.JsonElement?): String? =
        (element as? kotlinx.serialization.json.JsonArray)?.mapNotNull { entry ->
            text((entry as? kotlinx.serialization.json.JsonObject)?.get("name")) ?: text(entry)
        }?.distinct()?.joinToString(", ")?.takeIf { it.isNotEmpty() }
    // A country's code, where that is what comes, by its name.
    val origin = text(geographicOrigin)?.let { said ->
        if (said.length == 2 && said.all { it.isLetter() }) {
            java.util.Locale("", said.uppercase()).getDisplayCountry(java.util.Locale.ENGLISH).takeIf { it.isNotBlank() } ?: said
        } else {
            said
        }
    }
    return listOfNotNull(
        text(foundationYear)?.let { "Creation" to it },
        origin?.let { "Origin" to it },
        names(founders)?.let { "Founders" to it },
        names(styles)?.let { "Genres" to it },
    )
}

/** label/getPlaylists' answer, and a label page's playlists. */
@Serializable
internal data class QobuzLabelPlaylists(
    @SerialName("has_more") val hasMore: Boolean = false,
    val items: List<QobuzLabelPlaylist> = emptyList(),
)

@Serializable
internal data class QobuzLabelPlaylist(
    val id: Long = 0,
    val name: String? = null,
    val image: QobuzLabelPlaylistImage? = null,
)

@Serializable
internal data class QobuzLabelPlaylistImage(val rectangle: String? = null, val covers: List<String> = emptyList())

@Serializable
internal data class QobuzLabelArtists(val items: List<QobuzLabelArtist> = emptyList())

@Serializable
internal data class QobuzLabelArtist(val id: Long = 0, val name: String? = null, val image: QobuzImageHash? = null)

@Serializable
internal data class QobuzImageHash(val hash: String? = null, val format: String? = null)

internal fun QobuzLabelPlaylist.toPlaylist() = Playlist(
    id = id.toString(),
    name = name.orEmpty(),
    coverArtId = image?.rectangle?.takeIf { it.isNotBlank() } ?: image?.covers?.firstOrNull(),
    createdAt = 0,
    updatedAt = 0,
    trackIds = emptyList(),
    readOnly = true,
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
    @SerialName("last_release") val lastRelease: QobuzPageAlbum? = null,
    val playlists: QobuzArtistPlaylists? = null,
    val biography: QobuzBiography? = null,
)

/** An artist's biography: HTML of a few tags, its line ends breaks. */
@Serializable
internal data class QobuzBiography(val content: String? = null, val source: String? = null)

@Serializable
internal data class QobuzArtistPlaylists(
    @SerialName("has_more") val hasMore: Boolean = false,
    val items: List<QobuzArtistPlaylist> = emptyList(),
)

/** One of Qobuz's own playlists of an artist, as their page lists it: its picture wide, not square. */
@Serializable
internal data class QobuzArtistPlaylist(
    val id: Long = 0,
    val title: String = "",
    val images: QobuzPlaylistImages? = null,
)

@Serializable
internal data class QobuzPlaylistImages(val rectangle: List<String> = emptyList())

@Serializable
internal data class QobuzReleaseList(
    @SerialName("has_more") val hasMore: Boolean = false,
    val items: List<QobuzPageAlbum> = emptyList(),
)

/**
 * The artist page's sections, in the web player's words and the order of
 * Qobuz's phone app; the rest (purchase only, composer only) left out, and
 * critics' picks, which the page doesn't carry, read on their own.
 */
internal val RELEASE_SECTIONS = mapOf(
    "album" to "Albums",
    "epSingle" to "EPs & Singles",
    "live" to "Live",
    "compilation" to "Compilations",
    "other" to "Other",
)

/** Critics' picks, as artist/getReleasesList names them. */
internal const val AWARDED_RELEASES = "awardedRelease"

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

/** The page, with the artists Qobuz pairs with this one and the critics' picks among their releases, each read apart. */
internal fun QobuzArtistPage.toPage(similar: List<CatalogueArtist>, awarded: List<QobuzPageAlbum>): CatalogueProfile {
    fun albums(items: List<QobuzPageAlbum>) = items.filter { it.listed() }.distinctBy { it.id }.map { it.toAlbum() }
    val byType = releases.associateBy { it.type }
    val sections = RELEASE_SECTIONS.mapNotNull { (type, title) ->
        val albums = albums(byType[type]?.items.orEmpty())
        if (albums.isEmpty()) null else CatalogueSection(title, albums, key = type)
    }
    val latest = lastRelease?.takeIf { it.id.isNotBlank() && it.listed() }
    return CatalogueProfile(
        name = name?.display.orEmpty(),
        topTracks = topTracks.filter { it.rights?.let { r -> r.streamable || r.sampleable } != false }.map { it.toTrack() },
        sections = sections,
        similar = similar,
        imageId = images?.portrait?.let { portrait ->
            portrait.hash?.let { "https://static.qobuz.com/images/artists/covers/large/$it.${portrait.format ?: "jpg"}" }
        },
        latest = latest?.toAlbum(),
        latestDate = latest?.dates?.original,
        bio = biography?.content?.takeIf { it.isNotBlank() },
        awarded = albums(awarded).takeIf { it.isNotEmpty() }?.let { CatalogueSection("Critics' Pick", it, key = AWARDED_RELEASES) },
        playlists = playlists?.items.orEmpty().filter { it.id != 0L }.map {
            Playlist(
                id = it.id.toString(),
                name = it.title,
                coverArtId = it.images?.rectangle?.firstOrNull(),
                createdAt = 0,
                updatedAt = 0,
                trackIds = emptyList(),
                readOnly = true,
            )
        },
    )
}

/**
 * The label's page as Qobuz's app lays it out: popular tracks, its releases,
 * critics' picks, what it says of itself, its artists and its playlists.
 */
internal fun QobuzLabelPage.toPage(): CatalogueProfile {
    fun albums(key: String) = releases.firstOrNull { it.id == key }?.data?.items.orEmpty()
        .filter { it.listed() }.distinctBy { it.id }.map { it.toAlbum() }
    val all = albums("all")
    val awarded = albums("awardedReleases")
    val artists = topArtists?.let { runCatching { serverJson.decodeFromJsonElement(QobuzLabelArtists.serializer(), it) }.getOrNull() }
        ?.items.orEmpty().filter { it.id != 0L && !it.name.isNullOrBlank() }
        .map { artist ->
            val photo = artist.image?.takeIf { !it.hash.isNullOrBlank() }?.let { "https://static.qobuz.com/images/artists/covers/large/${it.hash}.${it.format ?: "jpg"}" }
            CatalogueArtist(artist.id.toString(), artist.name.orEmpty(), photo)
        }
    val lists = playlists?.let { runCatching { serverJson.decodeFromJsonElement(QobuzLabelPlaylists.serializer(), it) }.getOrNull() }
        ?.items.orEmpty().filter { it.id != 0L }.map { it.toPlaylist() }
    return CatalogueProfile(
        name = name.orEmpty(),
        topTracks = topTracks.filter { it.rights?.let { r -> r.streamable || r.sampleable } != false }.map { it.toTrack() },
        sections = if (all.isEmpty()) emptyList() else listOf(CatalogueSection("Releases", all, key = LABEL_RELEASES)),
        similar = artists,
        imageId = (image as? kotlinx.serialization.json.JsonPrimitive)?.takeIf { it.isString }?.content?.takeIf { it.startsWith("https://") },
        awarded = awarded.takeIf { it.isNotEmpty() }?.let { CatalogueSection("Critics' Picks", it, key = LABEL_AWARDED) },
        playlists = lists,
        bio = description?.takeIf { it.isNotBlank() },
        facts = facts(),
    )
}

/** A label's own release lists, by the keys its sections carry: everything, and the critics' picks. */
internal const val LABEL_RELEASES = "label:all"
internal const val LABEL_AWARDED = "label:awarded"

/** The releases Qobuz streams, as albums. */
internal fun QobuzReleaseList.toAlbums(): List<Album> = items.filter { it.listed() }.distinctBy { it.id }.map { it.toAlbum() }

internal fun QobuzLabel.toCatalogueLabel() = CatalogueLabel(id.toString(), name.orEmpty())

/** album/get, for a release's info page: what Qobuz's apps show under a release, read leniently. */
@Serializable
internal data class QobuzReleaseInfo(
    val id: String = "",
    val description: String? = null,
    val label: QobuzLabel? = null,
    val genre: QobuzGenre? = null,
    @SerialName("release_date_original") val releaseDateOriginal: String? = null,
    val duration: Long = 0,
    @SerialName("tracks_count") val tracksCount: Int = 0,
    @SerialName("media_count") val mediaCount: Int = 0,
    @SerialName("maximum_bit_depth") val bitDepth: kotlinx.serialization.json.JsonElement? = null,
    @SerialName("maximum_sampling_rate") val samplingRate: kotlinx.serialization.json.JsonElement? = null,
    val copyright: String? = null,
)

internal fun QobuzReleaseInfo.toInfo(): CatalogueReleaseInfo {
    fun number(element: kotlinx.serialization.json.JsonElement?): Double? =
        (element as? kotlinx.serialization.json.JsonPrimitive)?.content?.toDoubleOrNull()?.takeIf { it > 0 }
    val released = releaseDateOriginal?.let { date ->
        runCatching {
            java.time.LocalDate.parse(date.take(10))
                .format(java.time.format.DateTimeFormatter.ofPattern("d MMMM yyyy", java.util.Locale.ENGLISH))
        }.getOrNull()
    }
    val length = duration.takeIf { it > 0 }?.let { seconds ->
        val minutes = (seconds + 30) / 60
        if (minutes >= 60) "${minutes / 60} h ${minutes % 60} min" else "$minutes min"
    }
    val tracks = tracksCount.takeIf { it > 0 }?.let { count ->
        val songs = if (count == 1) "1 track" else "$count tracks"
        if (mediaCount > 1) "$songs on $mediaCount discs" else songs
    }
    val quality = number(bitDepth)?.let { bits ->
        val rate = number(samplingRate)?.let { khz -> " / ${if (khz % 1.0 == 0.0) khz.toInt().toString() else khz.toString()} kHz" }.orEmpty()
        "${bits.toInt()}-bit$rate"
    }
    return CatalogueReleaseInfo(
        facts = listOfNotNull(
            released?.let { "Released" to it },
            label?.name?.takeIf { it.isNotBlank() }?.let { "Label" to it },
            genre?.name?.takeIf { it.isNotBlank() }?.let { "Genre" to it },
            length?.let { "Length" to it },
            tracks?.let { "Tracks" to it },
            quality?.let { "Quality" to it },
            copyright?.trim()?.takeIf { it.isNotEmpty() }?.let { "Copyright" to it },
        ),
        about = description?.takeIf { it.isNotBlank() },
    )
}
