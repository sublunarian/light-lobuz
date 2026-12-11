package com.sublunar.amp.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import com.sublunar.amp.App
import com.sublunar.amp.art.ArtworkNeed
import com.sublunar.amp.data.Album
import com.sublunar.amp.data.CatalogueArtist
import com.sublunar.amp.data.CatalogueHit
import com.sublunar.amp.data.CatalogueProfile
import com.sublunar.amp.data.CatalogueSection
import com.sublunar.amp.data.CatalogueServer
import com.sublunar.amp.data.Playlist
import com.sublunar.amp.data.Track
import com.sublunar.amp.log.Log
import com.sublunar.amp.log.logName
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.components.ActionList
import com.sublunar.amp.ui.components.AppHeader
import com.sublunar.amp.ui.components.AppIcons
import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.ArtworkTile
import com.sublunar.amp.ui.components.BLEED_SPARE_PX
import com.sublunar.amp.ui.components.CenteredNote
import com.sublunar.amp.ui.components.EmptyState
import com.sublunar.amp.ui.components.GLYPH_PLAY_ROW_PX
import com.sublunar.amp.ui.components.GlyphPlayRow
import com.sublunar.amp.ui.components.HEADER_BAR_PX
import com.sublunar.amp.ui.components.HeaderOverPage
import com.sublunar.amp.ui.components.ListScreen
import com.sublunar.amp.ui.components.ROW_H_PX
import com.sublunar.amp.ui.components.ROW_TITLE_LINE_PX
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.SectionLabel
import com.sublunar.amp.ui.components.TabGlyphs
import com.sublunar.amp.ui.components.TextRole
import com.sublunar.amp.ui.components.TextRow
import com.sublunar.amp.ui.components.TrackRow
import com.sublunar.amp.ui.components.appClickable
import com.sublunar.amp.ui.components.headerTakesOverPx
import com.sublunar.amp.ui.components.rememberArtwork
import com.sublunar.amp.ui.components.rememberArtworkLoad
import com.sublunar.amp.ui.components.rememberListAnchor
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** An artist's page from the catalogue, by id. */
fun SimpleLightScreen<*>.openCatalogueArtist(id: String, name: String) =
    go { CatalogueArtistScreen(it, id, name) }

/**
 * An artist as the catalogue has them, as Qobuz's phone app lays them out:
 * their photo and name, the ways to follow and play them, their top tracks,
 * their latest release, then a row for each kind of release, sliding
 * sideways, each opening whole under See All, and the artists like them.
 * The library's artist page has only what of theirs was added.
 */
class CatalogueArtistScreen(
    sealed: SealedLightActivity,
    private val id: String,
    private val name: String,
) : AmpScreen<Unit>(sealed), LinkedPage {

    override val place: String get() = cataloguePlace("artist:$id")

    // On the screen, which outlives its composition under the pages it opens.
    private val page = mutableStateOf<CatalogueProfile?>(null)
    private val failed = mutableStateOf(false)
    private val radio = RadioStarter()

    override fun onScreenDestroy() {
        radio.gone = true
    }

    @Composable
    override fun Content() {
        LaunchedEffect(id) {
            if (page.value != null) return@LaunchedEffect
            val catalogue = App.serverClient.value as? CatalogueServer
            try {
                page.value = catalogue?.catalogueArtist(id)
                failed.value = page.value == null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AmpSync", "catalogue artist page failed: ${e.logName()}")
                failed.value = true
            }
        }
        val shown = page.value
        val title = shown?.name?.ifBlank { null } ?: name
        val listState = rememberListAnchor(place)
        var nameBottomPx by remember(id) { mutableStateOf(Int.MAX_VALUE) }
        val photo = rememberCataloguePhoto(title, shown?.imageId)
        val bleeds = photo != null
        val takesOverPx = headerTakesOverPx(nameBottomPx, bleeds)
        val nameScrolledAway by remember(takesOverPx) {
            derivedStateOf { listState.firstVisibleItemIndex > 0 || listState.firstVisibleItemScrollOffset >= takesOverPx }
        }
        val followed = title in App.library.likedArtistNames.collectAsState().value
        val favoriteRule by App.library.favoriteRule.collectAsState()

        LibrarySubPage {
            HeaderOverPage(
                bleeds = bleeds,
                solid = nameScrolledAway,
                header = { AppHeader(onBack = { goBack() }, title = title, titleShown = shown == null || nameScrolledAway) },
            ) {
                when {
                    shown == null && failed.value -> EmptyState("Qobuz didn't answer")
                    shown == null -> CenteredNote("Loading…")
                    else -> ScrollableList(state = listState, fadingBar = true, barTopPx = if (bleeds) HEADER_BAR_PX else 0) {
                        item(key = "name") { ArtistNameCard(title, photo, inList = true) { nameBottomPx = it } }
                        item(key = "play") {
                            Column {
                                GlyphPlayRow(
                                    liked = followed,
                                    onAdd = { go { CatalogueArtistAddScreen(it, title, shown.topTracks) } },
                                    onPlay = { play(shown.topTracks, title) },
                                    onRadio = { radio.start(this@CatalogueArtistScreen, title, shown.topTracks) },
                                    heightPx = GLYPH_PLAY_ROW_PX + if (bleeds) BLEED_SPARE_PX else 0,
                                )
                                Spacer(Modifier.height(px(PLAY_ROW_GAP_PX)))
                            }
                        }
                        if (shown.topTracks.isNotEmpty()) {
                            item(key = "top") {
                                ShelfHeading("Most Popular", first = true) {
                                    go { CatalogueTracksScreen(it, "Most Popular", shown.topTracks) }
                                }
                            }
                            itemsIndexed(shown.topTracks.take(TOP_SHOWN), key = { _, track -> "top-${track.id}" }) { index, track ->
                                TrackRow(
                                    title = track.title,
                                    subtitle = track.album,
                                    coverArtId = track.coverArtId,
                                    liked = favoriteRule.of(track),
                                    onClick = { playFromRow(shown.topTracks, index) },
                                    onLongClick = { go { TrackActionsScreen(it, track.id, known = track) } },
                                )
                            }
                        }
                        shown.latest?.let { latest ->
                            item(key = "latest") {
                                Column {
                                    ShelfHeading("Latest Release", first = shown.topTracks.isEmpty(), onSeeAll = null)
                                    LatestRelease(latest, shown.latestDate) { openAlbum(latest.id, Parent.Here) }
                                }
                            }
                        }
                        val shelves = listOfNotNull(shown.awarded) + shown.sections
                        shelves.forEach { section ->
                            item(key = "shelf-${section.key ?: section.title}") {
                                Column {
                                    ShelfHeading(section.title) { openSection(section) }
                                    Shelf(section.albums, key = { it.id }) { album ->
                                        ShelfTile(album.coverArtId, album.title, album.year?.toString().orEmpty(), AppIcons.Album) {
                                            openAlbum(album.id, Parent.Here)
                                        }
                                    }
                                }
                            }
                        }
                        if (shown.playlists.isNotEmpty()) {
                            item(key = "playlists") {
                                Column {
                                    ShelfHeading("Playlists") { go { CataloguePlaylistsScreen(it, title, shown.playlists) } }
                                    Shelf(shown.playlists, key = { it.id }) { playlist ->
                                        ShelfTile(playlist.coverArtId, playlist.name, "", AppIcons.QueueMusic) {
                                            go { PlaylistDetailScreen(it, playlist.id, playlist.name) }
                                        }
                                    }
                                }
                            }
                        }
                        if (shown.similar.isNotEmpty()) {
                            item(key = "similar") {
                                Column {
                                    ShelfHeading("Similar Artists") { go { CatalogueSimilarScreen(it, id, title) } }
                                    Shelf(shown.similar, key = { it.id }) { artist ->
                                        ShelfTile(artist.imageId, artist.name, "", TabGlyphs.Microphone, round = true) {
                                            openCatalogueArtist(artist.id, artist.name)
                                        }
                                    }
                                }
                            }
                        }
                        item(key = "end") { Spacer(Modifier.height(px(SHELF_GAP_ABOVE_PX))) }
                    }
                }
            }
        }
    }

    private fun openSection(section: CatalogueSection) {
        val key = section.key ?: return
        go { CatalogueReleasesScreen(it, id, title = section.title, key = key) }
    }

    private fun play(tracks: List<Track>, title: String) {
        if (tracks.isEmpty()) return App.tell("Nothing to play")
        App.playback.playQueue(tracks, 0, name = title)
        go { NowPlayingScreen(it) }
    }
}

/** Their photo from the catalogue, or null for none: artwork off, no picture, or one that won't load. */
@Composable
private fun SimpleLightScreen<*>.rememberCataloguePhoto(name: String, imageId: String?): ArtistPhoto? {
    val hidden by App.hideArtistPhoto.collectAsState()
    val sizePx = with(LocalDensity.current) { px(ARTIST_PHOTO_PX).roundToPx() }
    val photo = rememberArtworkLoad(imageId.takeIf { !hidden }, sizePx, ArtworkNeed.FOCUSED)
    if (hidden || imageId == null || (photo.image == null && photo.settled)) return null
    return ArtistPhoto(photo.image) { go { ArtistPhotoScreen(it, name, imageId) } }
}

/**
 * A section's name, a size up from the library's headings, with See All at the
 * right where the row has more to show: the whole line opens it.
 */
@Composable
private fun ShelfHeading(text: String, first: Boolean = false, onSeeAll: (() -> Unit)?) {
    Column {
        if (!first) Spacer(Modifier.height(px(SHELF_GAP_ABOVE_PX)))
        Row(
            modifier = Modifier.fillMaxWidth().then(if (onSeeAll != null) Modifier.appClickable(onClick = onSeeAll) else Modifier),
            // Both from the top, at one size: on one line.
            verticalAlignment = Alignment.Top,
        ) {
            Column(Modifier.weight(1f)) { SectionLabel(text, dim = false, startPx = 0, topPx = 0, large = true) }
            if (onSeeAll != null) {
                AppText(
                    "See All",
                    pxSp(LightType.FINE_PX),
                    lineHeight = pxSp(LightType.FINE_LINE_PX),
                    role = TextRole.Fine,
                    dim = true,
                )
            }
        }
    }
}

/** Items side by side, two and a half across, the rest a slide away. */
@Composable
private fun <T> Shelf(items: List<T>, key: (T) -> Any, tile: @Composable (T) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = px(SHELF_GAP_PX)
        val cell = (maxWidth - gap * 2) / SHELF_ACROSS
        LazyRow(horizontalArrangement = Arrangement.spacedBy(gap)) {
            items(items, key = key) { item ->
                Column(Modifier.width(cell)) { tile(item) }
            }
        }
    }
}

/** A cover filling its cell, square, or round for an artist, its name under it and a second line under that. */
@Composable
private fun ShelfTile(
    coverArtId: String?,
    title: String,
    subtitle: String,
    fallback: ImageVector,
    round: Boolean = false,
    onClick: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val cell = maxWidth
        Column(Modifier.fillMaxWidth().appClickable(onClick = onClick)) {
            Cover(coverArtId, cell, fallback, round)
            Spacer(Modifier.height(px(SHELF_TEXT_GAP_PX)))
            AppText(
                title,
                pxSp(LightType.FINE_PX),
                lineHeight = pxSp(LightType.FINE_LINE_PX),
                role = TextRole.Fine,
                maxLines = 1,
            )
            if (subtitle.isNotEmpty()) {
                AppText(
                    subtitle,
                    pxSp(LightType.FINE_PX),
                    lineHeight = pxSp(LightType.FINE_LINE_PX),
                    role = TextRole.Fine,
                    dim = true,
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun Cover(coverArtId: String?, size: Dp, fallback: ImageVector, round: Boolean = false) {
    val image = rememberArtwork(coverArtId, with(LocalDensity.current) { size.roundToPx() })
    ArtworkTile(
        image,
        size = size,
        corner = if (round) size / 2 else px(SHELF_CORNER_PX),
        fallback = fallback,
    )
}

/** The newest release: its cover as wide as a row's, and beside it its name, who it's by and the day it came out. */
@Composable
private fun LatestRelease(album: Album, date: String?, onClick: () -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth()) {
        val gap = px(SHELF_GAP_PX)
        val cell = (maxWidth - gap * 2) / SHELF_ACROSS
        Row(Modifier.fillMaxWidth().appClickable(onClick = onClick)) {
            Cover(album.coverArtId, cell, AppIcons.Album)
            Spacer(Modifier.width(px(LATEST_TEXT_GAP_PX)))
            Column(Modifier.weight(1f)) {
                AppText(
                    album.title,
                    pxSp(LightType.FINE_PX),
                    lineHeight = pxSp(LightType.FINE_LINE_PX),
                    role = TextRole.Fine,
                    maxLines = 3,
                )
                if (album.artist.isNotBlank()) {
                    AppText(
                        album.artist,
                        pxSp(LightType.FINE_PX),
                        lineHeight = pxSp(LightType.FINE_LINE_PX),
                        role = TextRole.Fine,
                        dim = true,
                        maxLines = 2,
                    )
                }
                releaseDay(date)?.let { day ->
                    Spacer(Modifier.height(px(SHELF_TEXT_GAP_PX)))
                    AppText(day, pxSp(LightType.FINE_PX), lineHeight = pxSp(LightType.FINE_LINE_PX), role = TextRole.Fine, dim = true)
                }
            }
        }
    }
}

/** "2026-12-10" as "December 10, 2026"; a year alone as itself. */
internal fun releaseDay(date: String?): String? {
    if (date.isNullOrBlank()) return null
    return runCatching { LocalDate.parse(date.take(10)).format(DateTimeFormatter.ofPattern("MMMM d, yyyy")) }
        .getOrNull() ?: date.take(4).takeIf { it.length == 4 && it.all(Char::isDigit) }
}

/** The "+" of an artist's catalogue page: following them, and their top tracks to a playlist. */
class CatalogueArtistAddScreen(
    sealed: SealedLightActivity,
    private val name: String,
    private val topTracks: List<Track>,
) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val followed = name in App.library.likedArtistNames.collectAsState().value
        ListScreen(onBack = { goBack() }, title = name, headingRows = true) {
            ActionList {
                FollowArtistRow(name, followed) { goBack() }
                if (topTracks.isNotEmpty()) AddToPlaylistRow(topTracks.map { it.id }) { goBack() }
            }
        }
    }
}

/** Follow or Unfollow, where a catalogue keeps who is followed; Like or Unlike elsewhere. */
@Composable
internal fun FollowArtistRow(name: String, followed: Boolean, done: () -> Unit) {
    val catalogue = App.source.collectAsState().value.supportsCatalogue
    val title = when {
        catalogue && followed -> "Unfollow Artist"
        catalogue -> "Follow Artist"
        followed -> "Unlike Artist"
        else -> "Like Artist"
    }
    TextRow(title = title) {
        App.scope.launch { App.library.setArtistLiked(name, !followed) }
        done()
    }
}

/**
 * Starts a radio from an artist's or a record's songs — see
 * LibraryRepository.radioOf — and opens the player on it, one asking at a time.
 * A page left while it asks drops the answer: going on would act on another.
 */
internal class RadioStarter {
    @Volatile var gone = false

    @Volatile private var asking = false

    fun start(screen: SimpleLightScreen<*>, name: String, seeds: List<Track>) {
        if (asking) return
        if (seeds.isEmpty()) return App.tell("No radio for $name")
        asking = true
        App.tell("Finding songs…")
        App.scope.launch {
            val radio = try {
                App.library.radioOf(seeds)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AmpSync", "radio failed: ${e.logName()}")
                emptyList()
            }
            withContext(Dispatchers.Main) {
                asking = false
                if (gone) return@withContext
                if (radio.isEmpty()) return@withContext App.tell("No radio for $name")
                App.playback.playQueue(radio, 0, name = "$name Radio")
                screen.go { NowPlayingScreen(it) }
            }
        }
    }
}

/** All of an artist's releases of one kind, newest first: a row's See All. */
class CatalogueReleasesScreen(
    sealed: SealedLightActivity,
    private val artistId: String,
    private val title: String,
    private val key: String,
) : CatalogueListScreen(sealed, "releases:$artistId:$key", title, emptyNote = "No releases", load = {
    catalogueReleases(artistId, key).map { CatalogueHit.OfRelease(it) }
})

/** All of an artist's top tracks, to play from. */
class CatalogueTracksScreen(
    sealed: SealedLightActivity,
    title: String,
    tracks: List<Track>,
) : CatalogueListScreen(sealed, "tracks:${tracks.firstOrNull()?.id}", title, emptyNote = "No tracks", load = {
    tracks.map { CatalogueHit.OfTrack(it) }
})

/** The catalogue's playlists of an artist. */
class CataloguePlaylistsScreen(
    sealed: SealedLightActivity,
    name: String,
    playlists: List<Playlist>,
) : CatalogueListScreen(sealed, "playlists:$name", "Playlists", emptyNote = "No playlists", load = {
    playlists.map { CatalogueHit.OfPlaylist(it, owner = "") }
})

/** As many artists like this one as the catalogue lists. */
class CatalogueSimilarScreen(
    sealed: SealedLightActivity,
    artistId: String,
    name: String,
) : CatalogueListScreen(sealed, "similar:$artistId", "Similar Artists", emptyNote = "No similar artists", load = {
    catalogueSimilarArtists(artistId).map { CatalogueHit.OfArtist(it) }
})

/** A list of the catalogue's, read once when it first shows: the pages See All opens. */
open class CatalogueListScreen(
    sealed: SealedLightActivity,
    private val key: String,
    private val title: String,
    private val emptyNote: String,
    private val load: suspend CatalogueServer.() -> List<CatalogueHit>,
) : AmpScreen<Unit>(sealed) {

    private val hits = mutableStateOf<List<CatalogueHit>?>(null)
    private val failed = mutableStateOf(false)

    @Composable
    override fun Content() {
        LaunchedEffect(key) {
            if (hits.value != null) return@LaunchedEffect
            val catalogue = App.serverClient.value as? CatalogueServer
            if (catalogue == null) {
                failed.value = true
                return@LaunchedEffect
            }
            try {
                hits.value = catalogue.load()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AmpSync", "catalogue list failed: ${e.logName()}")
                failed.value = true
            }
        }
        val favoriteRule by App.library.favoriteRule.collectAsState()
        val listState = rememberListAnchor("catalogue-list:$key")
        val shown = hits.value
        LibrarySubPage {
            AppHeader(onBack = { goBack() }, title = title)
            when {
                shown == null && failed.value -> EmptyState("Qobuz didn't answer")
                shown == null -> CenteredNote("Loading…")
                shown.isEmpty() -> EmptyState(emptyNote)
                else -> {
                    val tracks = shown.filterIsInstance<CatalogueHit.OfTrack>().map { it.track }
                    ScrollableList(state = listState) {
                        items(shown, key = { it.key }) { hit ->
                            CatalogueHitRow(hit, kind = false, favoriteRule = favoriteRule) { track ->
                                playFromRow(tracks, tracks.indexOf(track))
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Most Popular shows this many; See All has them all. */
private const val TOP_SHOWN = 5

/** Between one section and the next heading: as the library's artist pages leave between groups. */
private const val SHELF_GAP_ABOVE_PX = (ROW_H_PX - ROW_TITLE_LINE_PX) / 2

/** Two and a half covers across, so the row says it slides. */
private const val SHELF_ACROSS = 2.5f
private const val SHELF_GAP_PX = 30
private const val SHELF_CORNER_PX = 6
private const val SHELF_TEXT_GAP_PX = 14
private const val LATEST_TEXT_GAP_PX = 36
