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
import com.sublunar.amp.data.CatalogueArtistPage
import com.sublunar.amp.data.CatalogueServer
import com.sublunar.amp.log.Log
import com.sublunar.amp.log.logName
import com.sublunar.amp.ui.components.AppHeader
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
import kotlinx.coroutines.CancellationException

/**
 * An artist as the catalogue has them, by id: their top tracks, then every
 * release in the catalogue's own sections. The library's artist pages are built
 * from the library's songs by name, so they can't show what isn't in it.
 */
class CatalogueArtistScreen(
    sealed: SealedLightActivity,
    private val artistId: String,
    private val name: String,
) : AmpScreen<Unit>(sealed) {

    // On the screen, which outlives its composition under the pages it opens.
    private val page = mutableStateOf<CatalogueArtistPage?>(null)
    private val failed = mutableStateOf(false)

    @Composable
    override fun Content() {
        LaunchedEffect(artistId) {
            if (page.value != null) return@LaunchedEffect
            val catalogue = App.serverClient.value as? CatalogueServer
            try {
                page.value = catalogue?.catalogueArtist(artistId)
                failed.value = page.value == null
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AmpSync", "catalogue artist failed: ${e.logName()}")
                failed.value = true
            }
        }
        val favoriteRule by App.library.favoriteRule.collectAsState()
        val listState = rememberListAnchor("catalogue-artist:$artistId")
        LibrarySubPage {
            AppHeader(onBack = { goBack() }, title = page.value?.artist?.name?.ifBlank { null } ?: name)
            val shown = page.value
            when {
                shown == null && failed.value -> EmptyState("Qobuz didn't answer")
                shown == null -> CenteredNote("Loading…")
                shown.topTracks.isEmpty() && shown.sections.isEmpty() -> EmptyState("Nothing to play")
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
