package com.sublunar.amp.ui.screens

import androidx.compose.foundation.lazy.items
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import com.sublunar.amp.App
import com.sublunar.amp.data.Catalogue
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
 * Releases, Artists, Favorites or Following — as Qobuz's apps list them, newest
 * first. Read again each time it shows and when a favorite changes, so a like
 * undone is gone.
 */
class CatalogueLibraryScreen(sealed: SealedLightActivity, private val category: HomeCategory) : AmpScreen<Unit>(sealed) {

    // On the screen, which outlives its composition under the pages it opens.
    private val hits = mutableStateOf<List<CatalogueHit>?>(null)
    private val failed = mutableStateOf(false)

    @Composable
    override fun Content() {
        val changes by Catalogue.libraryChanges.collectAsState()
        LaunchedEffect(changes) {
            val catalogue = App.serverClient.value as? CatalogueServer ?: return@LaunchedEffect
            try {
                hits.value = catalogue.read()
                failed.value = false
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AmpSync", "catalogue library failed: ${e.logName()}")
                failed.value = true
            }
        }
        val favoriteRule by App.library.favoriteRule.collectAsState()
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
                            val kind = category == HomeCategory.FAVORITES || category == HomeCategory.RECENT
                            CatalogueHitRow(hit, kind = kind, favoriteRule = favoriteRule) { track ->
                                playFromRow(tracks, tracks.indexOf(track))
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun CatalogueServer.read(): List<CatalogueHit> = when (category) {
        HomeCategory.RECENT -> catalogueRecent()
        HomeCategory.NEW_RELEASES -> catalogueNewReleases().map { CatalogueHit.OfRelease(it) }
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
        HomeCategory.NEW_RELEASES -> "No new releases"
        else -> "No favorites yet"
    }
}
