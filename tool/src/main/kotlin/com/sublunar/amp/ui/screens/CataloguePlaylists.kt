package com.sublunar.amp.ui.screens

import com.sublunar.amp.data.shuffled
import com.thelightphone.sdk.SimpleLightScreen
import com.sublunar.amp.ui.components.GlyphPlayRow
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import com.sublunar.amp.App
import com.sublunar.amp.data.CatalogueServer
import com.sublunar.amp.data.Playlist
import com.sublunar.amp.data.PlaylistDraft
import com.sublunar.amp.data.PlaylistDrafts
import com.sublunar.amp.data.PlaylistMode
import com.sublunar.amp.data.Track
import com.sublunar.amp.log.Log
import com.sublunar.amp.log.logName
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.components.ActionList
import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.ListScreen
import com.sublunar.amp.ui.components.ScrollableList
import com.sublunar.amp.ui.components.TextRole
import com.sublunar.amp.ui.components.TextRow
import com.sublunar.amp.ui.components.appClickable
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp
import com.thelightphone.sdk.SealedLightActivity
import com.thelightphone.sdk.ui.LightThemeTokens
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/**
 * A new playlist as Qobuz's app makes one: its mode (Private, Public or
 * Collaborative), its title, already filled in, and what it says of itself;
 * then Create. [trackIds] go in it as it is made; [onCreated] runs once it is.
 */
class CataloguePlaylistNewScreen(
    sealed: SealedLightActivity,
    private val trackIds: List<String>,
    private val onCreated: () -> Unit,
) : AmpScreen<Unit>(sealed) {

    // On the screen, so a field's typing comes back to them.
    private val mode = mutableStateOf(PlaylistMode.PRIVATE)
    private val title = mutableStateOf<String?>(null)
    private val description = mutableStateOf("")

    @Composable
    override fun Content() {
        val playlists by App.playlists.allPlaylists.collectAsState()
        val name = title.value ?: freshName(playlists)
        ListScreen(onBack = { goBack() }, title = "New Playlist") {
            ScrollableList {
                item(key = "mode") {
                    Column {
                        FieldLabel("Mode")
                        Row(
                            Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(px(CHIP_GAP_PX)),
                        ) {
                            PlaylistMode.entries.forEach { each ->
                                Chip(each.label, picked = each == mode.value) { mode.value = each }
                            }
                        }
                    }
                }
                item(key = "title") {
                    Column {
                        FieldLabel("Title")
                        Field(name, placeholder = "") {
                            enterText("Title", name, TextKind.NAME) { typed -> title.value = typed.trim().ifEmpty { null } }
                        }
                    }
                }
                item(key = "description") {
                    Column {
                        FieldLabel("Description")
                        Field(description.value, placeholder = "Optional", lines = DESCRIPTION_LINES) {
                            enterText("Description", description.value, TextKind.NAME) { typed -> description.value = typed.trim() }
                        }
                    }
                }
                item(key = "create") {
                    Column {
                        Spacer(Modifier.height(px(FIELD_GAP_PX)))
                        CreateButton { create(name) }
                        Spacer(Modifier.height(px(FIELD_GAP_PX)))
                    }
                }
            }
        }
    }

    private fun create(name: String) {
        PlaylistDrafts.put(name, PlaylistDraft(description.value, mode.value))
        // The songs are part of the create — see newPlaylist.
        App.scope.launch { App.playlists.createPlaylist(name, trackIds) }
        goBack()
        onCreated()
    }
}

/** "New Playlist", or the first "New Playlist [n]" not taken, as Qobuz's app numbers them. */
private fun freshName(playlists: List<Playlist>): String {
    val taken = playlists.mapTo(HashSet()) { it.name.trim().lowercase() }
    if (NEW_NAME.lowercase() !in taken) return NEW_NAME
    return generateSequence(2) { it + 1 }.map { "$NEW_NAME [$it]" }.first { it.lowercase() !in taken }
}

@Composable
private fun FieldLabel(text: String) {
    AppText(
        text,
        pxSp(LightType.DETAIL_PX),
        lineHeight = pxSp(LightType.DETAIL_LINE_PX),
        role = TextRole.Detail,
        dim = true,
        modifier = Modifier.padding(top = px(FIELD_GAP_PX), bottom = px(LABEL_GAP_PX)),
    )
}

/** What a field holds, in an outlined box; a tap types it. */
@Composable
private fun Field(text: String, placeholder: String, lines: Int = 1, onClick: () -> Unit) {
    val colors = LightThemeTokens.colors
    val shape = RoundedCornerShape(px(FIELD_CORNER_PX))
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = px(FIELD_PAD_PX * 2 + LightType.FINE_LINE_PX * lines))
            .clip(shape)
            .border(px(CHIP_EDGE_PX), colors.contentSecondary, shape)
            .appClickable(onClick = onClick)
            .padding(horizontal = px(FIELD_PAD_PX), vertical = px(FIELD_PAD_PX)),
        contentAlignment = Alignment.TopStart,
    ) {
        AppText(
            text.ifEmpty { placeholder },
            pxSp(LightType.FINE_PX),
            lineHeight = pxSp(LightType.FINE_LINE_PX),
            role = TextRole.Fine,
            dim = text.isEmpty(),
            maxLines = lines,
        )
    }
}

/** Create: the one filled button, at the form's foot. */
@Composable
private fun CreateButton(onClick: () -> Unit) {
    val colors = LightThemeTokens.colors
    val shape = RoundedCornerShape(px(FIELD_CORNER_PX))
    Box(
        Modifier
            .fillMaxWidth()
            .height(px(CHIP_H_PX))
            .clip(shape)
            .background(colors.content)
            .appClickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        AppText(
            "Create",
            pxSp(LightType.FINE_PX),
            lineHeight = pxSp(LightType.FINE_LINE_PX),
            role = TextRole.Fine,
            color = colors.background,
        )
    }
}

/**
 * A playlist page's +: Like (follow) another listener's playlist, or stop,
 * and Download. The account's own can't be followed, so has Download alone.
 */
class CataloguePlaylistAddScreen(
    sealed: SealedLightActivity,
    private val playlistId: String,
    private val playlistName: String,
    private val tracks: List<Track>,
) : AmpScreen<Unit>(sealed) {

    @Composable
    override fun Content() {
        val source by App.source.collectAsState()
        val playlist = App.playlists.allPlaylists.collectAsState().value.firstOrNull { it.id == playlistId }
        val own = playlist != null && !playlist.readOnly
        val followed = playlist?.readOnly == true
        ListScreen(onBack = { goBack() }, title = playlist?.name ?: playlistName, subtitle = "Playlist", headingRows = true) {
            ActionList {
                if (!own) {
                    TextRow(title = if (followed) "Unlike Playlist" else "Like Playlist") {
                        follow(!followed)
                        goBack()
                    }
                }
                DownloadRows(source, tracks, "Download Playlist")
            }
        }
    }

    private fun follow(follow: Boolean) {
        App.scope.launch {
            val catalogue = App.serverClient.value as? CatalogueServer ?: return@launch
            try {
                catalogue.followPlaylist(playlistId, follow)
                App.playlists.refreshPlaylists()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w("AmpSync", "playlist follow failed: ${e.logName()}")
                App.tell("Qobuz didn't answer")
            }
        }
    }
}

/** The row at a catalogue playlist's head: + (Like, Download), Play, Shuffle. */
@Composable
internal fun SimpleLightScreen<*>.CataloguePlaylistButtons(
    playlistId: String,
    name: String,
    tracks: List<Track>,
    play: (List<Track>) -> Unit,
) {
    val followed = App.playlists.allPlaylists.collectAsState().value.any { it.id == playlistId && it.readOnly }
    Column {
        GlyphPlayRow(
            liked = followed,
            onAdd = { go { CataloguePlaylistAddScreen(it, playlistId, name, tracks) } },
            onPlay = { play(tracks) },
            onShuffle = { play(shuffled(tracks)) },
        )
        Spacer(Modifier.height(px(PLAY_ROW_GAP_PX)))
    }
}

private const val NEW_NAME = "New Playlist"

/** The description's box: room for a few lines. */
private const val DESCRIPTION_LINES = 3

/** Above each field's label. */
private const val FIELD_GAP_PX = 36

/** Between a label and its field. */
private const val LABEL_GAP_PX = 12

/** Inside a field, around its text. */
private const val FIELD_PAD_PX = 28

private const val FIELD_CORNER_PX = 20
