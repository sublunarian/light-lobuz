package com.sublunar.amp.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import com.sublunar.amp.App
import com.sublunar.amp.data.CatalogueProfile
import com.sublunar.amp.data.CatalogueServer
import com.sublunar.amp.log.Log
import com.sublunar.amp.log.logName
import com.sublunar.amp.ui.components.AppHeader
import com.sublunar.amp.ui.components.ArtistRow
import com.sublunar.amp.ui.components.AppIcons
import com.sublunar.amp.ui.components.CenteredNote
import com.sublunar.amp.ui.components.EmptyState
import com.sublunar.amp.ui.components.ROW_H_PX
import com.sublunar.amp.ui.components.ROW_TITLE_LINE_PX
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.SectionLabel
import com.sublunar.amp.ui.components.TrackRow
import com.sublunar.amp.ui.components.rememberListAnchor
import com.sublunar.amp.ui.px
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import kotlinx.coroutines.CancellationException

/** An artist's page from the catalogue, by id. */
fun SimpleLightScreen<*>.openCatalogueArtist(id: String, name: String) =
    go { CatalogueProfileScreen(it, "artist:$id", name) { catalogueArtist(id) } }

/** A label's page from the catalogue, by id. */
fun SimpleLightScreen<*>.openCatalogueLabel(id: String, name: String) =
    go { CatalogueProfileScreen(it, "label:$id", name) { catalogueLabel(id) } }

/**
 * An artist or a label as the catalogue has them, by id: their top tracks,
 * then every release in the catalogue's own sections, then, for an artist,
 * the artists the catalogue pairs with them. The library's artist
 * pages are built from the library's songs by name, so they can't show what
 * isn't in it.
 */
class CatalogueProfileScreen(
    sealed: SealedLightActivity,
    private val key: String,
    private val name: String,
    private val load: suspend CatalogueServer.() -> CatalogueProfile,
) : AmpScreen<Unit>(sealed), LinkedPage {

    override val place: String get() = cataloguePlace(key)

    // On the screen, which outlives its composition under the pages it opens.
    private val page = mutableStateOf<CatalogueProfile?>(null)
    private val failed = mutableStateOf(false)

    @Composable
    override fun Content() {
        LaunchedEffect(key) {
            if (page.value != null) return@LaunchedEffect
            val catalogue = App.serverClient.value as? CatalogueServer
            try {
                page.value = catalogue?.load()
                failed.value = page.value == null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AmpSync", "catalogue page failed: ${e.logName()}")
                failed.value = true
            }
        }
        val favoriteRule by App.library.favoriteRule.collectAsState()
        val listState = rememberListAnchor("catalogue-$key")
        LibrarySubPage {
            AppHeader(onBack = { goBack() }, title = page.value?.name?.ifBlank { null } ?: name)
            val shown = page.value
            when {
                shown == null && failed.value -> EmptyState("Qobuz didn't answer")
                shown == null -> CenteredNote("Loading…")
                shown.topTracks.isEmpty() && shown.sections.isEmpty() && shown.similar.isEmpty() -> EmptyState("Nothing to play")
                else -> ScrollableList(state = listState) {
                    if (shown.topTracks.isNotEmpty()) {
                        item(key = "top") { Heading("Top Tracks", first = true) }
                        // A few shown, as the library's artist pages show their popular songs; all of them queued.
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
                    shown.sections.forEachIndexed { at, section ->
                        item(key = "section-$at") { Heading(section.title, first = at == 0 && shown.topTracks.isEmpty()) }
                        itemsIndexed(section.albums, key = { _, album -> "$at-${album.id}" }) { _, album ->
                            TrackRow(
                                title = album.title,
                                // A record without a year as tall as one with, as on the library's artist pages.
                                subtitle = album.year?.toString() ?: "",
                                coverArtId = album.coverArtId,
                                fallback = AppIcons.Album,
                                liked = favoriteRule.of(album),
                                onClick = { openAlbum(album.id, Parent.Here) },
                            )
                        }
                    }
                    if (shown.similar.isNotEmpty()) {
                        item(key = "similar") {
                            Heading("Similar Artists", first = shown.topTracks.isEmpty() && shown.sections.isEmpty())
                        }
                        itemsIndexed(shown.similar, key = { _, artist -> "similar-${artist.id}" }) { _, artist ->
                            ArtistRow(
                                name = artist.name,
                                imageId = artist.imageId,
                                onClick = { openCatalogueArtist(artist.id, artist.name) },
                            )
                        }
                    }
                }
            }
        }
    }
}

/** A section's name over its rows, as the library's artist pages head their groups. */
@Composable
private fun Heading(text: String, first: Boolean) {
    Column {
        if (!first) Spacer(Modifier.height(px(HEADING_GAP_PX)))
        SectionLabel(text, dim = false, startPx = 0, topPx = 0)
    }
}

private const val HEADING_GAP_PX = (ROW_H_PX - ROW_TITLE_LINE_PX) / 2

private const val TOP_SHOWN = 5
