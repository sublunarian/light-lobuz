package com.sublunar.amp.ui.screens

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import com.sublunar.amp.App
import com.sublunar.amp.data.CatalogueArtist
import com.sublunar.amp.data.CatalogueHit
import com.sublunar.amp.data.CatalogueHome
import com.sublunar.amp.data.CatalogueServer
import com.sublunar.amp.log.Log
import com.sublunar.amp.log.logName
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.PlayerTheme
import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.TextRole
import com.sublunar.amp.ui.components.appClickable
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import com.thelightphone.sdk.ui.LightIcon
import com.thelightphone.sdk.ui.LightIcons
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * A library page's title, with a magnifying glass after it: a tap searches
 * what the page lists, in the library alone. Only library pages have it, so it
 * also tells them from an album, a playlist or the catalogue's own pages.
 * [line] is a second, dim line under the title; with [titleShown] false the
 * title is faded out and the glass stays.
 */
@Composable
internal fun LibrarySearchTitle(title: String, line: String? = null, titleShown: Boolean = true, onSearch: () -> Unit) {
    val alpha by animateFloatAsState(if (titleShown) 1f else 0f, label = "librarySearchTitle")
    Box(
        Modifier.fillMaxWidth().fillMaxHeight().appClickable(onClick = onSearch),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f, fill = false).alpha(alpha), horizontalAlignment = Alignment.CenterHorizontally) {
                AppText(title, pxSp(LightType.FINE_PX), role = TextRole.Subheading, maxLines = 1)
                if (line != null) {
                    AppText(line, pxSp(LightType.DETAIL_PX), role = TextRole.Detail, dim = true, maxLines = 1)
                }
            }
            Spacer(Modifier.width(px(GLASS_GAP_PX)))
            LightIcon(LightIcons.SEARCH, size = GLASS_UNITS, contentDescription = "Search library")
        }
    }
}

/** The glass at one grid unit, as the source picker's chevron: about the title's cap height. */
private const val GLASS_UNITS = 1f
private const val GLASS_GAP_PX = 16

/** A row for the library's search: what it is called, and by whom. */
internal fun searchEntry(hit: CatalogueHit): HomeEntry {
    val (chip, title, subtitle) = when (hit) {
        is CatalogueHit.OfTrack -> Triple(HomeChip.TRACKS, hit.track.title, hit.track.artist)
        is CatalogueHit.OfRelease -> Triple(HomeChip.RELEASES, hit.album.title, hit.album.artist)
        is CatalogueHit.OfPlaylist -> Triple(HomeChip.PLAYLISTS, hit.playlist.name, "Playlist")
        is CatalogueHit.OfArtist -> Triple(HomeChip.ARTISTS, hit.artist.name, "Artist")
        is CatalogueHit.OfLabel -> Triple(HomeChip.LABELS, hit.label.name, "Label")
    }
    return HomeEntry(hit, chip, title, subtitle, added = 0, played = 0, downloaded = false, followed = false)
}

/** Searches [hits] from a library page, on a page of its own over it: back returns to the page. */
internal fun SimpleLightScreen<*>.searchLibrary(hits: List<CatalogueHit>) {
    CatalogueHomeState.scope.value = hits.map(::searchEntry)
    CatalogueHomeState.searching.value = true
    LibraryNav.openSearch(withKeyboard = true)
    go { LibrarySearchScreen(it) }
}

/** Searches the whole library from its home, where search is drawn in place. Read as it opens. */
internal fun searchWholeLibrary() {
    CatalogueHomeState.scope.value = CatalogueHomeState.home?.let(::everything).orEmpty()
    CatalogueHomeState.searching.value = true
    LibraryNav.openSearch(withKeyboard = true)
    App.scope.launch {
        val catalogue = App.serverClient.value as? CatalogueServer ?: return@launch
        try {
            val home = catalogue.catalogueHome() ?: return@launch
            CatalogueHomeState.home = home
            CatalogueHomeState.scope.value = everything(home)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("AmpSync", "library search failed: ${e.logName()}")
        }
    }
}

/** All the library lists: its playlists, releases, tracks, artists and labels. */
private fun everything(home: CatalogueHome): List<HomeEntry> {
    val library = home.library
    val hits = home.playlists.map { CatalogueHit.OfPlaylist(it, owner = "") } +
        library.releases.map { CatalogueHit.OfRelease(it) } +
        library.tracks.map { CatalogueHit.OfTrack(it) } +
        library.artists.map { CatalogueHit.OfArtist(it) } +
        library.labels.map { CatalogueHit.OfLabel(it) }
    return hits.distinctBy { it.key }.map(::searchEntry)
}

/** What is on the phone: songs downloaded, and the releases, artists and playlists with any of them; or the liked ones alone. */
internal fun downloadedHits(likedOnly: Boolean = false): List<CatalogueHit> {
    val ids = App.library.downloadedTrackIds.value
    val tracks = App.library.fullTracks.value.filter { it.id in ids }
    if (likedOnly) {
        val liked = tracks.filter { it.liked }
        val likedAlbums = liked.mapNotNullTo(HashSet()) { it.albumId }
        return App.library.albums.value.filter { it.id in likedAlbums && it.liked }.map { CatalogueHit.OfRelease(it) } +
            liked.map { CatalogueHit.OfTrack(it) }
    }
    val albums = tracks.mapNotNullTo(HashSet()) { it.albumId }
    val names = tracks.flatMapTo(HashSet()) { listOf(it.artist.lowercase(), it.albumArtist.lowercase()) }
    return App.playlists.allPlaylists.value.filter { list -> list.trackIds.any { it in ids } }.map { CatalogueHit.OfPlaylist(it, owner = "") } +
        App.library.albums.value.filter { it.id in albums }.map { CatalogueHit.OfRelease(it) } +
        tracks.map { CatalogueHit.OfTrack(it) } +
        App.library.artists.value.filter { it.name.lowercase() in names }.map { CatalogueHit.OfArtist(it.asCatalogueArtist()) }
}

/** One of the library's own artists, known by name alone: see [CatalogueHomeResults]. */
internal fun com.sublunar.amp.data.Artist.asCatalogueArtist() = CatalogueArtist(id = "", name = name, imageId = imageId)

/**
 * The library's search over a library page: what [CatalogueHomeState.scope]
 * holds. Back from it, or from its keyboard, returns to the page.
 */
class LibrarySearchScreen(sealed: SealedLightActivity) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val active by LibraryNav.searchActive.collectAsState()
        // The search's own back ends it: this page goes with it.
        LaunchedEffect(active) { if (!active) goBack() }
        PlayerTheme(library = true) {
            Box(Modifier.fillMaxSize()) { SearchView() }
        }
    }

    override fun onScreenDestroy() {
        if (LibraryNav.searchActive.value) LibraryNav.closeSearch()
    }
}

/** What one of the library's tab pages lists, as it lists it: filters and all. */
internal fun tabHits(tab: LibraryTab): List<CatalogueHit> = when (tab) {
    LibraryTab.PLAYLISTS -> App.sortedPlaylists.value.items.map { CatalogueHit.OfPlaylist(it, owner = "") }
    LibraryTab.SONGS -> App.sortedSongs.value.items.map { CatalogueHit.OfTrack(it) }
    LibraryTab.ALBUMS -> App.sortedAlbums.value.items.map { CatalogueHit.OfRelease(it) }
    LibraryTab.ARTISTS -> App.sortedArtists.value.items.map { CatalogueHit.OfArtist(it.asCatalogueArtist()) }
}
