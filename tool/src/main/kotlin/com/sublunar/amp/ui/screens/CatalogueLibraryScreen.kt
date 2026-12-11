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
 * One of the library home's lists for a catalogue — Tracks, Releases, Artists,
 * Favorites or Following — as Qobuz's apps list them, newest first. Read again
 * each time it shows and when a favorite changes, so a like undone is gone.
 */
class CatalogueLibraryScreen(sealed: SealedLightActivity, private val category: HomeCategory) : AmpScreen<Unit>(sealed) {

    // On the screen, which outlives its composition under the pages it opens.
    private val library = mutableStateOf<CatalogueLibrary?>(null)
    private val failed = mutableStateOf(false)

    @Composable
    override fun Content() {
        val changes by Catalogue.libraryChanges.collectAsState()
        LaunchedEffect(changes) {
            val catalogue = App.serverClient.value as? CatalogueServer ?: return@LaunchedEffect
            try {
                library.value = catalogue.catalogueLibrary()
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
        val hits = library.value?.let { hitsOf(it) }
        LibrarySubPage {
            AppHeader(onBack = { goBack() }, title = category.title)
            when {
                hits == null && failed.value -> EmptyState("Qobuz didn't answer")
                hits == null -> CenteredNote("Loading…")
                hits.isEmpty() -> EmptyState(emptyNote())
                else -> {
                    val tracks = hits.filterIsInstance<CatalogueHit.OfTrack>().map { it.track }
                    ScrollableList(state = listState) {
                        items(hits, key = { it.key }) { hit ->
                            CatalogueHitRow(hit, kind = category == HomeCategory.FAVORITES, favoriteRule = favoriteRule) { track ->
                                playFromRow(tracks, tracks.indexOf(track))
                            }
                        }
                    }
                }
            }
        }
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
        else -> "No favorites yet"
    }
}
