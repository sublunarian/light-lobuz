package com.sublunar.lobuz.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.runtime.Composable
import com.sublunar.lobuz.ui.components.LocalHeadedLists
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import com.sublunar.lobuz.App
import com.sublunar.lobuz.data.CatalogueProfile
import com.sublunar.lobuz.data.CatalogueServer
import com.sublunar.lobuz.log.Log
import com.sublunar.lobuz.log.logName
import com.sublunar.lobuz.ui.components.AppHeader
import com.sublunar.lobuz.ui.components.AppIcons
import com.sublunar.lobuz.ui.components.CenteredNote
import com.sublunar.lobuz.ui.components.EmptyState
import com.sublunar.lobuz.ui.components.ROW_H_PX
import com.sublunar.lobuz.ui.components.ROW_TITLE_LINE_PX
import com.sublunar.lobuz.ui.components.ScrollableList
import com.sublunar.lobuz.ui.components.SectionLabel
import com.sublunar.lobuz.ui.components.TrackRow
import com.sublunar.lobuz.ui.components.rememberListAnchor
import com.sublunar.lobuz.ui.px
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.SimpleLightScreen
import kotlinx.coroutines.CancellationException

/** A label's page from the catalogue, by id. */
fun SimpleLightScreen<*>.openCatalogueLabel(id: String, name: String) =
    go { CatalogueProfileScreen(it, "label:$id", name) { catalogueLabel(id) } }

/**
 * A label as the catalogue has it, by id: its top tracks, then its releases.
 * An artist's catalogue page is CatalogueArtistScreen.
 */
class CatalogueProfileScreen(
    sealed: SealedLightActivity,
    private val key: String,
    private val name: String,
    private val load: suspend CatalogueServer.() -> CatalogueProfile,
) : LobuzScreen<Unit>(sealed), LinkedPage {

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
                Log.w("LobuzSync", "catalogue page failed: ${e.logName()}")
                failed.value = true
            }
        }
        val listState = rememberListAnchor("catalogue-$key")
        LibrarySubPage {
            AppHeader(onBack = { goBack() }, title = page.value?.name?.ifBlank { null } ?: name)
            val shown = page.value
            // Most Popular and each kind of record, a list under its own heading.
            CompositionLocalProvider(LocalHeadedLists provides true) {
            when {
                shown == null && failed.value -> EmptyState("Qobuz didn't answer")
                shown == null -> CenteredNote("Loading…")
                shown.topTracks.isEmpty() && shown.sections.isEmpty() -> EmptyState("Nothing to play")
                else -> ScrollableList(state = listState) {
                    if (shown.topTracks.isNotEmpty()) {
                        item(key = "top") { Heading("Most Popular", first = true) }
                        // A few shown, as the library's artist pages show their popular songs; all of them queued.
                        itemsIndexed(shown.topTracks.take(TOP_SHOWN), key = { _, track -> "top-${track.id}" }) { index, track ->
                            TrackRow(
                                title = track.title,
                                subtitle = track.album,
                                coverArtId = track.coverArtId,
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
                                onClick = { openAlbum(album.id, Parent.Here) },
                            )
                        }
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
