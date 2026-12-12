package com.sublunar.lobuz.source.local

import com.sublunar.lobuz.data.MusicServer
import com.sublunar.lobuz.data.MusicSource
import com.sublunar.lobuz.data.ServerFeatures
import com.sublunar.lobuz.data.SourceKind
import com.sublunar.lobuz.data.StreamFormat
import com.sublunar.lobuz.source.AddAction
import com.sublunar.lobuz.source.AddEntry
import com.sublunar.lobuz.source.ConnectionRow
import com.sublunar.lobuz.source.PhoneLibrary
import com.sublunar.lobuz.source.SourceCapabilities
import com.sublunar.lobuz.source.SourceProvider
import com.sublunar.lobuz.source.SourceUi

/**
 * The phone's own music folder — the same files the Light Music app plays.
 *
 * No field on a MusicSource is this kind's own: there is nothing to sign in
 * to and nowhere to point.
 */
object LocalProvider : SourceProvider {
    override val kind = SourceKind.LOCAL

    /** The id the phone's own music always has — there can only be one. */
    const val SOURCE_ID = "local"

    fun newSource(hidden: Set<String> = setOf(LightMusicFolder.LIGHT_MUSIC.id)): MusicSource = MusicSource(
        id = SOURCE_ID,
        kind = SourceKind.LOCAL,
        name = "Local Music",
        libraries = LightMusicFolder.LIBRARIES,
        hiddenLibraryIds = hidden.toList(),
    )

    /** The phone's own music is never transcoded at all. */
    override val streamFormats: List<StreamFormat> get() = emptyList()

    /**
     * There is no server behind it, so everything that lives on one — ratings,
     * radio, a scan to ask for — is unavailable, and downloading means nothing
     * when the audio is already here. Playlists are the phone's own m3u8 files,
     * which can start empty, and likes are kept in a file beside them. The
     * original download reads as possible only because there is nothing to
     * narrow: no screen offers a download here. Libraries are Lobuz's own folder
     * and Light's Music tool (see [LightMusicFolder]), once that can be read.
     */
    override fun capabilities(features: ServerFeatures?) = SourceCapabilities(
        likes = true,
        ratings = false,
        radio = false,
        downloads = false,
        originalDownload = true,
        serverScan = false,
        libraries = true,
        releaseTypes = true,
        popularSongs = false,
        artistPhotos = false,
    )

    /** There is no server behind the phone's own music at all. */
    override fun createClient(source: MusicSource): MusicServer? = null

    override val ui: SourceUi get() = LocalUi

    override val phoneLibrary: PhoneLibrary get() = LocalLibrary
}

private object LocalUi : SourceUi {
    // Only ever one: it is the phone, and there is only one phone.
    override val addEntries = listOf(
        AddEntry(
            "Local Music",
            AddAction.OpenScreen { LocalMusicChoiceScreen(it) },
            singleton = true,
            selfHosted = false,
        ),
    )

    /** Nothing to connect to: the music is on the phone. */
    override fun connection(source: MusicSource): ConnectionRow? = null
}
