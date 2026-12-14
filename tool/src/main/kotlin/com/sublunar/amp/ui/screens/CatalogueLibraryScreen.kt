package com.sublunar.amp.ui.screens

import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import com.sublunar.amp.App
import com.sublunar.amp.data.Catalogue
import com.sublunar.amp.data.CatalogueArtist
import com.sublunar.amp.data.CatalogueLabel
import com.sublunar.amp.data.CatalogueHit
import com.sublunar.amp.data.CatalogueLibrary
import com.sublunar.amp.data.CatalogueServer
import com.sublunar.amp.data.HomeCategory
import com.sublunar.amp.log.Log
import com.sublunar.amp.log.logName
import com.sublunar.amp.ui.components.AppHeader
import com.sublunar.amp.ui.components.CenteredNote
import com.sublunar.amp.ui.components.EmptyState
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.rememberListAnchor
import com.thelightphone.sdk.SealedLightActivity
import kotlinx.coroutines.CancellationException
import androidx.compose.runtime.remember
import com.sublunar.amp.ui.components.HeaderAction
import com.sublunar.amp.ui.components.AppIcons

/**
 * One of the library home's lists for a catalogue — All, Tracks,
 * Releases, Artists, Favorites, Following or Purchased — as Qobuz's apps list them, newest
 * first. Read again each time it shows and when a favorite changes, so a like
 * undone is gone.
 */
class CatalogueLibraryScreen(sealed: SealedLightActivity, private val category: HomeCategory) : AmpScreen<Unit>(sealed) {

    // On the screen, which outlives its composition under the pages it opens;
    // from the last time the list showed, so it opens at once.
    private val hits = mutableStateOf(lastShown[category])
    private val failed = mutableStateOf(false)

    /** For All's Recently Played: when each began to play here, by key. */
    private val played = mutableStateOf<Map<String, Long>>(emptyMap())

    @Composable
    override fun Content() {
        val changes by Catalogue.libraryChanges.collectAsState()
        LaunchedEffect(changes) {
            val catalogue = App.serverClient.value as? CatalogueServer ?: return@LaunchedEffect
            try {
                hits.value = catalogue.read().also { lastShown[category] = it }
                if (category == HomeCategory.RECENT) played.value = catalogue.catalogueLibrary().playedAt
                failed.value = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AmpSync", "catalogue library failed: ${e.logName()}")
                failed.value = true
            }
        }
        val anchor = "catalogue-library:${category.name}"
        val listState = rememberListAnchor(anchor)
        val sort = rememberCatalogueSort(ALL_SORT, ALL_ADDED)
        val sourceId = App.source.collectAsState().value.id
        val playlistPlays = App.settings.playlistPlays.state.collectAsState().value[sourceId].orEmpty()
        val read = hits.value
        val shown = remember(read, sort, played.value, playlistPlays) {
            if (category == HomeCategory.RECENT && read != null) sortedAll(read, sort, played.value, playlistPlays) else read
        }
        LibrarySubPage {
            AppHeader(
                onBack = { goBack() },
                titleContent = { LibrarySearchTitle(category.title) { searchLibrary(shown.orEmpty()) } },
                // All is sorted as More chooses; the rest as Qobuz's apps list them.
                rightAction = if (category != HomeCategory.RECENT) null else HeaderAction(AppIcons.Sort) {
                    go { CatalogueMoreScreen(it, category.title, ALL_SORT, ALL_SORTS, anchor = anchor) }
                },
            )
            when {
                shown == null && failed.value -> EmptyState("Qobuz didn't answer")
                shown == null -> CenteredNote("Loading…")
                shown.isEmpty() -> EmptyState(emptyNote())
                else -> {
                    val tracks = shown.filterIsInstance<CatalogueHit.OfTrack>().map { it.track }
                    ScrollableList(state = listState) {
                        items(shown, key = { it.key }) { hit ->
                            // In the mixed lists, each row says what it is.
                            val kind = category in MIXED
                            CatalogueHitRow(hit, kind = kind, onArtist = ::openLibraryArtist, onLabel = ::openLibraryLabel) { track ->
                                playFromRow(tracks, tracks.indexOf(track))
                            }
                        }
                    }
                }
            }
        }
    }

    /** An artist from the library: what of theirs was added, with the way to their whole page. */
    private fun openLibraryArtist(artist: CatalogueArtist) {
        go { CatalogueLibraryArtistScreen(it, artist.id, artist.name, artist.imageId) }
    }

    /** A label from the library: what of it was added, with the way to its whole page. */
    private fun openLibraryLabel(label: CatalogueLabel) {
        go { CatalogueLibraryArtistScreen(it, label.id, label.name, label.imageId, label = true) }
    }

    private suspend fun CatalogueServer.read(): List<CatalogueHit> = when (category) {
        HomeCategory.RECENT -> catalogueRecent()
        HomeCategory.PURCHASED -> cataloguePurchases()
        else -> hitsOf(catalogueLibrary())
    }

    private fun hitsOf(library: CatalogueLibrary): List<CatalogueHit> = when (category) {
        HomeCategory.SONGS -> library.tracks.map { CatalogueHit.OfTrack(it) }
        HomeCategory.ALBUMS -> library.releases.map { CatalogueHit.OfRelease(it) }
        HomeCategory.ARTISTS -> library.artists.map { CatalogueHit.OfArtist(it) }
        HomeCategory.FAVORITES -> library.favorites
        HomeCategory.FOLLOWING -> library.following
        else -> emptyList()
    }

    private fun emptyNote(): String = when (category) {
        HomeCategory.SONGS -> "No tracks in your library"
        HomeCategory.ALBUMS -> "No releases in your library"
        HomeCategory.ARTISTS -> "No artists in your library"
        HomeCategory.FOLLOWING -> "You don't follow anyone yet"
        HomeCategory.RECENT -> "Your library is empty"
        HomeCategory.PURCHASED -> "Nothing purchased yet"
        else -> "No favorites yet"
    }
}

/**
 * All, in [sort]'s order: as added (the order read, newest first), as last
 * played here (never played after, as added), or by name.
 */
private fun sortedAll(
    hits: List<CatalogueHit>,
    sort: CatalogueSort,
    played: Map<String, Long>,
    playlistPlays: Map<String, Long>,
): List<CatalogueHit> {
    val rank = hits.withIndex().associate { it.value.key to it.index }
    fun playedAt(hit: CatalogueHit) = if (hit is CatalogueHit.OfPlaylist) playlistPlays[hit.playlist.id] ?: 0L else played[hit.key] ?: 0L
    val natural = when (sort.id) {
        ALL_PLAYED.id -> compareByDescending<CatalogueHit> { playedAt(it) }.thenBy { rank[it.key] ?: 0 }
        ALL_NAME.id -> compareBy<CatalogueHit> { searchEntry(it).title.lowercase() }
        else -> compareBy<CatalogueHit> { rank[it.key] ?: 0 }
    }
    return hits.sortedWith(if (sort.reversed) natural.reversed() else natural)
}

private val ALL_ADDED = CatalogueSortOption("added", "Recently Added", descendingByNature = true)
private val ALL_PLAYED = CatalogueSortOption("played", "Recently Played", descendingByNature = true)
private val ALL_NAME = CatalogueSortOption("name", "Alphabetical", descendingByNature = false)
private val ALL_SORTS = listOf(ALL_ADDED, ALL_PLAYED, ALL_NAME)
private const val ALL_SORT = "all.sort"

/** Each list as it last showed, for it to open on while it is read again. */
private val lastShown = java.util.concurrent.ConcurrentHashMap<HomeCategory, List<CatalogueHit>>()

/** The lists that mix kinds, where each row says what it is. */
private val MIXED = setOf(HomeCategory.FAVORITES, HomeCategory.RECENT, HomeCategory.PURCHASED)
