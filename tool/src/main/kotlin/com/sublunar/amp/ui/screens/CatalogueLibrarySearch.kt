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
    // The switch test: search is the footer's alone, the title just a title.
    val glass = !searchSwitchShown()
    Box(
        Modifier.fillMaxWidth().fillMaxHeight().then(if (glass) Modifier.appClickable(onClick = onSearch) else Modifier),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f, fill = false).alpha(alpha), horizontalAlignment = Alignment.CenterHorizontally) {
                AppText(title, pxSp(LightType.FINE_PX), role = TextRole.Subheading, maxLines = 1)
                if (line != null) {
                    AppText(line, pxSp(LightType.DETAIL_PX), role = TextRole.Detail, dim = true, maxLines = 1)
                }
            }
            if (glass) {
                Spacer(Modifier.width(px(GLASS_GAP_PX)))
                LightIcon(LightIcons.SEARCH, size = GLASS_UNITS, contentDescription = "Search library")
            }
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

/** Searches the whole library from a library page, on a page of its own over it: back returns to the page. */
internal fun SimpleLightScreen<*>.searchLibrary() {
    prepareLibrarySearch()
    LibraryNav.openSearch(withKeyboard = true)
    go { LibrarySearchScreen(it) }
}

/** Searches the whole library from its home, where search is drawn in place. */
internal fun searchWholeLibrary() {
    prepareLibrarySearch()
    LibraryNav.openSearch(withKeyboard = true)
}

/** The library's search, all of it, no chip picked: read as it opens, from the last read meanwhile. */
internal fun prepareLibrarySearch() {
    CatalogueHomeState.searchPicked.value = emptySet()
    CatalogueHomeState.searching.value = true
    CatalogueHomeState.home?.let { CatalogueHomeState.searchData.value = librarySearchData(it) }
    App.scope.launch {
        val catalogue = App.serverClient.value as? CatalogueServer ?: return@launch
        try {
            val home = catalogue.catalogueHome() ?: return@launch
            CatalogueHomeState.home = home
            CatalogueHomeState.searchData.value = librarySearchData(home)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("AmpSync", "library search failed: ${e.logName()}")
        }
    }
}

/**
 * The library's search over a library page: the whole library, with its
 * chips. Back from it, or from its keyboard, returns to the page.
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

