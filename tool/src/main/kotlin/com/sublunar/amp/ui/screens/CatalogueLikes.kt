package com.sublunar.amp.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import com.sublunar.amp.App
import com.sublunar.amp.data.Album
import com.sublunar.amp.data.Track

/**
 * Whether a song is liked, for the heart on its row: as liked here since it
 * was read, else as the library holds it (a liked song's album is always in
 * it), else as it came. Only where a catalogue keeps likes: elsewhere none.
 */
@Composable
fun rememberSongLiked(): (Track) -> Boolean {
    val catalogue = App.source.collectAsState().value.supportsCatalogue
    val tracks by App.library.fullTracks.collectAsState()
    val likes by App.library.songLikes.collectAsState()
    val liked = remember(tracks) { tracks.filter { it.liked }.mapTo(HashSet()) { it.id } }
    return remember(catalogue, liked, likes) {
        { track -> catalogue && (likes[track.id] ?: (track.id in liked || track.liked)) }
    }
}

/** Whether an album is liked: as liked here since it was read, else as the library or its page holds it. */
@Composable
fun rememberAlbumLiked(): (Album) -> Boolean {
    val likes by App.library.albumLikes.collectAsState()
    val rule by App.library.favoriteRule.collectAsState()
    return remember(likes, rule) { { album -> likes[album.id] ?: rule.of(album) } }
}
