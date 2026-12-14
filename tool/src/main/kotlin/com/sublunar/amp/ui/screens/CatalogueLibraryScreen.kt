package com.sublunar.amp.ui.screens

import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import com.sublunar.amp.App
import com.sublunar.amp.data.Catalogue
import com.sublunar.amp.data.ArtistCredit
import com.sublunar.amp.data.CatalogueArtist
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

/**
 * One of the library home's lists for a catalogue — Recently Added, Tracks,
 * Releases, Artists, Favorites, Following or Purchased — as Qobuz's apps list them, newest
 * first. Read again each time it shows and when a favorite changes, so a like
 * undone is gone.
 */
class CatalogueLibraryScreen(sealed: SealedLightActivity, private val category: HomeCategory) : AmpScreen<Unit>(sealed) {

    // On the screen, which outlives its composition under the pages it opens;
    // from the last time the list showed, so it opens at once.
    private val hits = mutableStateOf(lastShown[category])
    private val failed = mutableStateOf(false)

    @Composable
    override fun Content() {
        val changes by Catalogue.libraryChanges.collectAsState()
        LaunchedEffect(changes) {
            val catalogue = App.serverClient.value as? CatalogueServer ?: return@LaunchedEffect
            try {
                hits.value = catalogue.read().also { lastShown[category] = it }
                failed.value = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AmpSync", "catalogue library failed: ${e.logName()}")
                failed.value = true
            }
        }
        val listState = rememberListAnchor("catalogue-library:${category.name}")
        val shown = hits.value
        LibrarySubPage {
            AppHeader(onBack = { goBack() }, title = category.title)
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
                            CatalogueHitRow(hit, kind = kind, onArtist = ::openLibraryArtist) { track ->
                                playFromRow(tracks, tracks.indexOf(track))
                            }
                        }
                    }
                }
            }
        }
    }

    /**
     * An artist from the library: what of theirs was added, under their name as
     * the records or the songs credit it, with the way to their whole page. One
     * only followed, with nothing added, opens that page.
     */
    private fun openLibraryArtist(artist: CatalogueArtist) {
        val credit = listOf(ArtistCredit.ALBUM, ArtistCredit.SONG)
            .firstOrNull { App.library.tracksForArtist(artist.name, it).isNotEmpty() }
        if (credit == null) {
            openCatalogueArtist(artist.id, artist.name)
        } else {
            go { ArtistDetailScreen(it, artist.name, credit, catalogueId = artist.id) }
        }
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

/** Each list as it last showed, for it to open on while it is read again. */
private val lastShown = java.util.concurrent.ConcurrentHashMap<HomeCategory, List<CatalogueHit>>()

/** The lists that mix kinds, where each row says what it is. */
private val MIXED = setOf(HomeCategory.FAVORITES, HomeCategory.RECENT, HomeCategory.PURCHASED)
