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
 * A catalogue playlist's card at the top of its page, as an artist's: its
 * picture, square where theirs is round, rising behind the header; its name;
 * and who made it ("Playlist by Qobuz") close under that, as "Artist" is.
 * Words alone with artwork off. [onTitleBottom], where the name ends, for the
 * header to take the name once it has scrolled under it.
 */
@Composable
internal fun CataloguePlaylistCard(playlistId: String, name: String, onTitleBottom: (Int) -> Unit) {
    val held = Catalogue.playlists.collectAsState().value[playlistId]
    val listed = App.playlists.allPlaylists.collectAsState().value.firstOrNull { it.id == playlistId }
    val artworkHidden by App.hideAlbumPageArtwork.collectAsState()
    val artPx = with(LocalDensity.current) { px(ARTIST_PHOTO_PX).roundToPx() }
    val cover = rememberArtworkLoad((held?.coverArtId ?: listed?.coverArtId).takeUnless { artworkHidden }, artPx, ArtworkNeed.FOCUSED)
    Column {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = px(SCROLLBAR_LANE_PX - LIST_EDGE_PX), bottom = px(PLAYLIST_NAME_GAP_PX)),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (!artworkHidden) {
                ArtworkTile(cover.image, size = px(ARTIST_PHOTO_PX), fallback = AppIcons.QueueMusic)
                Spacer(Modifier.height(px(PLAYLIST_COVER_GAP_PX)))
            }
            AppText(
                listed?.name ?: name,
                pxSp(LightType.COPY_PX),
                lineHeight = pxSp(LightType.COPY_LINE_PX),
                role = TextRole.Copy,
                align = TextAlign.Center,
                exact = true,
                modifier = Modifier.fillMaxWidth().onGloballyPositioned { onTitleBottom(it.boundsInParent().bottom.toInt()) },
            )
        }
        KindLine(held?.owner?.let { "Playlist by $it" } ?: "Playlist")
    }
}

/** Under the name, as under an artist's: see ArtistNameCard. */
private const val PLAYLIST_NAME_GAP_PX = 16

/**
 * Picture to name: a record's gap, not an artist's three-rows' worth, so the
 * page ends with its second track, whole. Measured on the phone.
 */
private const val PLAYLIST_COVER_GAP_PX = 32
