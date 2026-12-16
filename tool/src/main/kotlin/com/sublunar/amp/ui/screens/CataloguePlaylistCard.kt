package com.sublunar.amp.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.boundsInParent
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.style.TextAlign
import com.sublunar.amp.App
import com.sublunar.amp.art.ArtworkNeed
import com.sublunar.amp.data.Catalogue
import com.sublunar.amp.ui.LightType
import com.sublunar.amp.ui.SDK_GREY
import com.sublunar.amp.ui.components.AppIcons
import com.sublunar.amp.ui.components.AppText
import com.sublunar.amp.ui.components.ArtworkTile
import com.sublunar.amp.ui.components.LIST_EDGE_PX
import com.sublunar.amp.ui.components.SCROLLBAR_LANE_PX
import com.sublunar.amp.ui.components.TextRole
import com.sublunar.amp.ui.components.rememberArtworkLoad
import com.sublunar.amp.ui.px
import com.sublunar.amp.ui.pxSp

/**
 * A catalogue playlist's card at the top of its page, as a record's: its
 * picture, its name, and who made it ("Playlist by Qobuz"). Words alone with
 * artwork off or no picture. [onTitleBottom], where the name ends, for the
 * header to take the name once it has scrolled under it.
 */
@Composable
internal fun CataloguePlaylistCard(playlistId: String, name: String, onTitleBottom: (Int) -> Unit) {
    val held = Catalogue.playlists.collectAsState().value[playlistId]
    val listed = App.playlists.allPlaylists.collectAsState().value.firstOrNull { it.id == playlistId }
    val artworkHidden by App.hideAlbumPageArtwork.collectAsState()
    val artPx = with(LocalDensity.current) { px(PLAYLIST_COVER_PX).roundToPx() }
    val cover = rememberArtworkLoad((held?.coverArtId ?: listed?.coverArtId).takeUnless { artworkHidden }, artPx, ArtworkNeed.FOCUSED)
    val coverless = artworkHidden || (cover.settled && cover.image == null)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(start = px(SCROLLBAR_LANE_PX - LIST_EDGE_PX), bottom = px(PLAYLIST_TEXT_TO_BUTTONS_PX)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        if (!coverless) {
            ArtworkTile(cover.image, size = px(PLAYLIST_COVER_PX), fallback = AppIcons.QueueMusic)
            Spacer(Modifier.height(px(PLAYLIST_COVER_TO_TEXT_PX)))
        }
        AppText(
            listed?.name ?: name,
            pxSp(LightType.COPY_PX),
            lineHeight = pxSp(LightType.COPY_LINE_PX),
            role = TextRole.Copy,
            maxLines = PLAYLIST_TITLE_LINES,
            align = TextAlign.Center,
            exact = true,
            modifier = Modifier.fillMaxWidth().onGloballyPositioned { onTitleBottom(it.boundsInParent().bottom.toInt()) },
        )
        Spacer(Modifier.height(px(LightType.FINE_LINE_PX - LightType.FINE_PX)))
        AppText(
            held?.owner?.let { "Playlist by $it" } ?: "Playlist",
            pxSp(LightType.DETAIL_PX),
            lineHeight = pxSp(PLAYLIST_SUB_LINE_PX),
            role = TextRole.Copy,
            color = SDK_GREY,
            align = TextAlign.Center,
            maxLines = 1,
            exact = true,
        )
    }
}

// As a record's card: see AlbumDetailScreen.
private const val PLAYLIST_COVER_PX = 400
private const val PLAYLIST_COVER_TO_TEXT_PX = 32
private const val PLAYLIST_TEXT_TO_BUTTONS_PX = 23
private const val PLAYLIST_TITLE_LINES = 3
private const val PLAYLIST_SUB_LINE_PX = 50
