package com.sublunar.amp.source.qobuz

import com.sublunar.amp.data.Album
import com.sublunar.amp.data.Catalogue
import com.sublunar.amp.data.Playlist
import com.sublunar.amp.data.ReleaseType
import com.sublunar.amp.data.ServerException
import com.sublunar.amp.data.Track
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

// Qobuz's API is undocumented: every field has a default, so a response that
// leaves one out, or sends null, still reads.

@Serializable
internal data class QobuzPage<T>(
    val items: List<T> = emptyList(),
    val total: Int = 0,
    val offset: Int = 0,
    val limit: Int = 0,
)

@Serializable
internal data class QobuzImage(
    val small: String? = null,
    val thumbnail: String? = null,
    val large: String? = null,
)

@Serializable
internal data class QobuzArtist(
    val id: Long = 0,
    val name: String? = null,
    val image: QobuzImage? = null,
    @SerialName("favorited_at") val favoritedAt: Long? = null,
)

@Serializable
internal data class QobuzLabel(
    val id: Long = 0,
    val name: String? = null,
    @SerialName("favorited_at") val favoritedAt: Long? = null,
)

@Serializable
internal data class QobuzGenre(val id: Long = 0, val name: String? = null)

@Serializable
internal data class QobuzAlbum(
    val id: String = "",
    val title: String = "",
    val version: String? = null,
    val artist: QobuzArtist? = null,
    val image: QobuzImage? = null,
    val duration: Long = 0,
    @SerialName("tracks_count") val tracksCount: Int = 0,
    @SerialName("released_at") val releasedAt: Long? = null,
    @SerialName("release_date_original") val releaseDateOriginal: String? = null,
    val genre: QobuzGenre? = null,
    val streamable: Boolean = true,
    @SerialName("release_type") val releaseType: String? = null,
    @SerialName("product_type") val productType: String? = null,
    val tracks: QobuzPage<QobuzTrack>? = null,
    val label: QobuzLabel? = null,
    @SerialName("favorited_at") val favoritedAt: Long? = null,
    @SerialName("purchased_at") val purchasedAt: Long? = null,
)

@Serializable
internal data class QobuzTrack(
    val id: Long = 0,
    val title: String = "",
    val version: String? = null,
    val duration: Long = 0,
    @SerialName("track_number") val trackNumber: Int? = null,
    @SerialName("media_number") val mediaNumber: Int? = null,
    val performer: QobuzArtist? = null,
    val composer: QobuzArtist? = null,
    val album: QobuzAlbum? = null,
    val streamable: Boolean = true,
    /** Whether a 30-second preview plays when the whole track won't. */
    val sampleable: Boolean = false,
    @SerialName("favorited_at") val favoritedAt: Long? = null,
    @SerialName("purchased_at") val purchasedAt: Long? = null,
    /** In a playlist, this entry's own id: what a remove or a move names, as a song can be in it twice. */
    @SerialName("playlist_track_id") val playlistTrackId: Long? = null,
    /** In a playlist, when this entry was added: Recently Added. */
    @SerialName("created_at") val createdAt: Long? = null,
) {
    /** Neither the track nor its preview plays — rights, region: Qobuz's own apps leave it out. */
    val playable: Boolean get() = streamable || sampleable
}

@Serializable
internal data class QobuzOwner(val id: Long = 0, val name: String? = null)

@Serializable
internal data class QobuzPlaylist(
    val id: Long = 0,
    val name: String = "",
    val owner: QobuzOwner? = null,
    @SerialName("tracks_count") val tracksCount: Int = 0,
    @SerialName("created_at") val createdAt: Long = 0,
    @SerialName("updated_at") val updatedAt: Long = 0,
    /** When the account subscribed to someone else's playlist. */
    @SerialName("subscribed_at") val subscribedAt: Long? = null,
    val images300: List<String> = emptyList(),
    val images: List<String> = emptyList(),
    @SerialName("image_rectangle") val imageRectangle: List<String> = emptyList(),
    val tracks: QobuzPage<QobuzTrack>? = null,
    val description: String? = null,
    @SerialName("is_public") val isPublic: Boolean = false,
    @SerialName("is_collaborative") val isCollaborative: Boolean = false,
)

/** What artist/getSimilarArtists answers. */
@Serializable
internal data class QobuzSimilarArtists(val artists: QobuzPage<QobuzArtist>? = null)

/** What dynamic/suggest answers: songs to follow the ones it was given. */
@Serializable
internal data class QobuzSuggestions(val tracks: QobuzPage<QobuzTrack>? = null)

/** favorite/getUserFavorites' answer, and purchase/getUserPurchases', which has the same shape. */
@Serializable
internal data class QobuzFavorites(
    val albums: QobuzPage<QobuzAlbum>? = null,
    val tracks: QobuzPage<QobuzTrack>? = null,
    val artists: QobuzPage<QobuzArtist>? = null,
    val labels: QobuzPage<QobuzLabel>? = null,
)

@Serializable
internal data class QobuzUserPlaylists(val playlists: QobuzPage<QobuzPlaylist>? = null)

@Serializable
internal data class QobuzRestriction(val code: String? = null)

@Serializable
internal data class QobuzFileUrl(
    val url: String? = null,
    @SerialName("format_id") val formatId: Int? = null,
    val sample: Boolean = false,
    /** What the play is reported with afterwards — see QobuzPlays. */
    val blob: String? = null,
    val restrictions: List<QobuzRestriction> = emptyList(),
)

@Serializable
internal data class QobuzUserCredential(
    val parameters: QobuzCredentialParameters? = null,
    val label: String? = null,
)

@Serializable
internal data class QobuzCredentialParameters(
    @SerialName("short_label") val shortLabel: String? = null,
    @SerialName("lossless_streaming") val losslessStreaming: Boolean? = null,
)

@Serializable
internal data class QobuzUser(
    val id: Long = 0,
    val login: String? = null,
    @SerialName("display_name") val displayName: String? = null,
    val credential: QobuzUserCredential? = null,
)

@Serializable
internal data class QobuzLogin(
    val user: QobuzUser? = null,
    @SerialName("user_auth_token") val userAuthToken: String? = null,
)

@Serializable
internal data class QobuzOAuthToken(
    val token: String? = null,
    @SerialName("user_auth_token") val userAuthToken: String? = null,
)

@Serializable
internal data class QobuzError(val status: String? = null, val code: Int? = null, val message: String? = null)

/** What Qobuz said no with. [code] is its own, which is the HTTP status as often as not. */
class QobuzException(message: String, status: Int?, val code: Int? = null) : ServerException(message, status) {
    override val refusedLogin: Boolean get() = status == 401 || code == 401
}

/** "Title (Version)", as Qobuz's own apps write a remaster or a live take. */
internal fun titled(title: String, version: String?): String =
    if (version.isNullOrBlank() || title.contains(version, ignoreCase = true)) title else "$title ($version)"

internal fun QobuzAlbum.cover(): String? = image?.large ?: image?.small ?: image?.thumbnail

internal fun QobuzAlbum.year(): Int? =
    releaseDateOriginal?.take(4)?.toIntOrNull()
        ?: releasedAt?.let { java.time.Instant.ofEpochSecond(it).atZone(java.time.ZoneOffset.UTC).year }

internal fun QobuzAlbum.toAlbum(liked: Boolean): Album = Album(
    id = id,
    title = titled(title, version),
    artist = artist?.name.orEmpty(),
    coverArtId = cover(),
    durationMs = duration * 1000,
    songCount = tracksCount,
    year = year(),
    releaseDate = (releasedAt ?: 0L) * 1000,
    liked = liked,
    genre = genre?.name.orEmpty(),
    releaseType = ReleaseType.of(listOfNotNull(releaseType, productType)),
)

/**
 * The app's track, from Qobuz's. [onAlbum] is the album it was listed under,
 * for the album pages that list tracks without repeating their album in each.
 * One Qobuz won't stream in full plays its 30-second preview, and its title
 * says so; one with neither is left out before it gets here ([QobuzTrack.playable]).
 */
internal fun QobuzTrack.toTrack(onAlbum: QobuzAlbum? = null, liked: Boolean = false): Track {
    val album = album ?: onAlbum
    val albumArtist = album?.artist?.name.orEmpty()
    val name = titled(title, version)
    return Track(
        id = id.toString(),
        title = if (streamable) name else "$name$PREVIEW_MARK",
        artist = performer?.name ?: albumArtist,
        album = album?.let { titled(it.title, it.version) }.orEmpty(),
        albumArtist = albumArtist,
        albumId = album?.id?.ifBlank { null },
        coverArtId = album?.cover(),
        durationMs = duration * 1000,
        trackNumber = trackNumber,
        discNumber = mediaNumber,
        year = album?.year(),
        playCount = 0,
        lastPlayedMs = 0,
        liked = liked,
        genre = album?.genre?.name.orEmpty(),
        composer = composer?.name.orEmpty(),
        // Every Qobuz original is FLAC; what reaches the phone is the format asked for.
        codec = "flac",
    )
}

internal fun QobuzPlaylist.toPlaylist(userId: String): Playlist = Playlist(
    id = id.toString(),
    name = name,
    coverArtId = cover().also { Catalogue.keepPlaylist(id.toString(), owner?.name, it) },
    // Added to the library: made here, or followed — a followed playlist's own making is another listener's.
    createdAt = (subscribedAt ?: createdAt) * 1000,
    updatedAt = updatedAt * 1000,
    trackIds = emptyList(),
    // Another listener's playlist, followed: Qobuz takes no edits to it from this account.
    readOnly = owner != null && owner.id.toString() != userId,
)

internal fun QobuzPlaylist.cover(): String? = (images300 + images + imageRectangle).firstOrNull()

/** What a track's title carries when Qobuz will only play its 30-second preview. */
internal const val PREVIEW_MARK = " · Preview"
