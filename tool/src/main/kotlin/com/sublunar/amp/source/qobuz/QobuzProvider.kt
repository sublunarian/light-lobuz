package com.sublunar.amp.source.qobuz

import com.sublunar.amp.data.MusicServer
import com.sublunar.amp.data.MusicSource
import com.sublunar.amp.data.ServerFeatures
import com.sublunar.amp.data.SourceKind
import com.sublunar.amp.data.StreamFormat
import com.sublunar.amp.source.AddAction
import com.sublunar.amp.source.AddEntry
import com.sublunar.amp.source.ConnectionRow
import com.sublunar.amp.source.SourceCapabilities
import com.sublunar.amp.source.SourceProvider
import com.sublunar.amp.source.SourceUi

/**
 * A Qobuz account. Of a MusicSource's fields, `token` and `userId` are this
 * kind's own, from the sign-in; `username` is the name Qobuz shows.
 */
object QobuzProvider : SourceProvider {
    override val kind = SourceKind.QOBUZ

    /**
     * FLAC at CD quality as the original — the most the LP3 can play, so
     * hi-res is never asked for — and MP3 at 320 kbps. Qobuz serves both as
     * files, with their lengths, so they seek like files.
     */
    override val streamFormats: List<StreamFormat> = listOf(StreamFormat.RAW, StreamFormat.MP3)

    override fun qualityLabel(source: MusicSource, format: StreamFormat): String? = when (format) {
        StreamFormat.RAW -> "FLAC 16-bit/44.1 kHz"
        StreamFormat.MP3 -> "MP3 320 kbps"
        else -> null
    }

    /**
     * Favorites, not ratings; Qobuz's own radio; downloads in either quality,
     * kept where only Lobuz can play them and gone with the sign-in.
     */
    override fun capabilities(features: ServerFeatures?) = SourceCapabilities(
        likes = true,
        ratings = false,
        radio = true,
        downloads = true,
        originalDownload = true,
        serverScan = false,
        libraries = false,
        releaseTypes = true,
        popularSongs = false,
        catalogue = true,
    )

    /** Songs fetched one at a time, by hand, and no more than a listener would buy in a day. */
    override val dailyDownloadCap: Int get() = DAILY_DOWNLOADS
    override val autoDownloads: Boolean get() = false

    private const val DAILY_DOWNLOADS = 500

    /** The web player's keys, and the play reports waiting to go. */
    override fun attach(filesDir: java.io.File) {
        QobuzKeyStore.attach(filesDir)
        QobuzOutbox.attach(filesDir)
        QobuzLibraryStore.attach(filesDir)
    }

    /** The library kept for the pages goes with the sign-in; the downloads go with the source. */
    override suspend fun signOut(source: MusicSource) {
        QobuzLibraryStore.forget(source.userId)
    }

    override fun createClient(source: MusicSource): MusicServer? =
        if (source.token.isBlank() || source.userId.isBlank()) null else QobuzClient(source.token, source.userId)

    override val ui: SourceUi get() = QobuzUi

    /** One account is one source: a second sign-in to it updates the first. */
    override fun isSameServer(existing: MusicSource, incoming: MusicSource): Boolean =
        existing.userId.isNotBlank() && existing.userId == incoming.userId
}

private object QobuzUi : SourceUi {
    override val addEntries = listOf(
        AddEntry("Qobuz", AddAction.OpenScreen { QobuzLinkScreen(it) }, singleton = true, selfHosted = false),
    )

    override fun connection(source: MusicSource) =
        ConnectionRow("Sign in again") { QobuzLinkScreen(it, again = source) }
}
