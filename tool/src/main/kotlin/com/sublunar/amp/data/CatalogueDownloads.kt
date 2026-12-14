package com.sublunar.amp.data

import com.sublunar.amp.data.db.LibraryDao
import com.sublunar.amp.data.db.toEntity
import com.sublunar.amp.log.Log
import com.sublunar.amp.log.logName
import kotlinx.coroutines.CancellationException

/**
 * Songs a catalogue source downloads from outside the library: an album page
 * found by search, an artist's popular songs, a followed playlist. Their
 * tables hold only the library, and the Downloaded pages list what is in
 * them, so a download brings its song and album in, and sync keeps those
 * albums while any of their songs are on the phone.
 */
object CatalogueDownloads {

    /** [track] and its album into [dao]'s tables, where they aren't yet. */
    suspend fun adopt(client: MusicServer, dao: LibraryDao, track: Track) {
        if (client !is CatalogueServer) return
        try {
            if (dao.tracksByIds(listOf(track.id)).isEmpty()) dao.upsertTracks(listOf(track))
            val albumId = track.albumId ?: return
            if (dao.albumLibraries(listOf(albumId)).isEmpty()) {
                client.catalogueAlbum(albumId)?.let { dao.upsertAlbums(listOf(it.toEntity())) }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("AmpDl", "couldn't add a downloaded song's album: ${e.logName()}")
        }
    }

    /** The albums sync leaves in place though the library no longer lists them: those with downloads. */
    suspend fun kept(client: MusicServer, dao: LibraryDao): Set<String> =
        if (client is CatalogueServer) dao.downloadAlbumIds().toSet() else emptySet()
}
