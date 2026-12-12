package com.sublunar.lobuz.source.qobuz

import com.sublunar.lobuz.data.MusicServer
import com.sublunar.lobuz.data.MusicSource
import com.sublunar.lobuz.data.ServerFeatures
import com.sublunar.lobuz.data.SourceKind
import com.sublunar.lobuz.data.StreamFormat
import com.sublunar.lobuz.source.AddAction
import com.sublunar.lobuz.source.AddEntry
import com.sublunar.lobuz.source.ConnectionRow
import com.sublunar.lobuz.source.SourceCapabilities
import com.sublunar.lobuz.source.SourceProvider
import com.sublunar.lobuz.source.SourceUi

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

    /** Favorites, not ratings; Qobuz's own radio; no downloads or casting. */
    override fun capabilities(features: ServerFeatures?) = SourceCapabilities(
        likes = true,
        ratings = false,
        radio = true,
        downloads = false,
        originalDownload = false,
        serverScan = false,
        libraries = false,
        releaseTypes = true,
        popularSongs = false,
        catalogue = true,
    )

    /** The web player's keys, and the play reports waiting to go. */
    override fun attach(filesDir: java.io.File) {
        QobuzKeyStore.attach(filesDir)
        QobuzOutbox.attach(filesDir)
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
