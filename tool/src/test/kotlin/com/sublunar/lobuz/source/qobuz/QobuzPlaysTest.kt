package com.sublunar.lobuz.source.qobuz

import com.sublunar.lobuz.data.TimelineState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue
import kotlinx.coroutines.runBlocking

/** Each unbroken stretch of a play is reported on its own, as the web player does. */
class QobuzPlaysTest {

    private fun streamed(trackId: String) = runBlocking {
        QobuzStreams.address(trackId, QobuzClient.FLAC_CD, fresh = true) {
            QobuzFileUrl(url = "https://example.invalid/$trackId", formatId = QobuzClient.FLAC_CD, blob = "blob-$trackId")
        }
    }

    @Test
    fun `a pause ends a stretch and a seek ends another`() {
        streamed("1")
        val t0 = 1_000_000L
        val start = QobuzPlays.heard("s1", "1", TimelineState.PLAYING, 0, 300_000, now = t0)
        assertIs<QobuzPlays.Report.Start>(start.single())

        assertTrue(QobuzPlays.heard("s1", "1", TimelineState.PLAYING, 10_000, 300_000, now = t0 + 10_000).isEmpty())
        val paused = QobuzPlays.heard("s1", "1", TimelineState.PAUSED, 20_000, 300_000, now = t0 + 20_000).single()
        assertIs<QobuzPlays.Report.End>(paused)
        assertEquals(20, paused.listenedS)

        // Resumed a minute later, then a jump from 25 s to 200 s.
        assertTrue(QobuzPlays.heard("s1", "1", TimelineState.PLAYING, 20_000, 300_000, now = t0 + 80_000).isEmpty())
        val seek = QobuzPlays.heard("s1", "1", TimelineState.PLAYING, 200_000, 300_000, now = t0 + 85_000).single()
        assertIs<QobuzPlays.Report.End>(seek)
        assertEquals(5, seek.listenedS)
        assertEquals(paused.contextId, seek.contextId)

        val stopped = QobuzPlays.heard("s1", "1", TimelineState.STOPPED, 230_000, 300_000, now = t0 + 115_000).single()
        assertIs<QobuzPlays.Report.End>(stopped)
        assertEquals(30, stopped.listenedS)
    }

    @Test
    fun `a stop while paused reports nothing more`() {
        streamed("2")
        val t0 = 2_000_000L
        QobuzPlays.heard("s2", "2", TimelineState.PLAYING, 0, 300_000, now = t0)
        QobuzPlays.heard("s2", "2", TimelineState.PAUSED, 5_000, 300_000, now = t0 + 5_000)
        assertTrue(QobuzPlays.heard("s2", "2", TimelineState.STOPPED, 5_000, 300_000, now = t0 + 60_000).isEmpty())
    }

    @Test
    fun `timestamps always carry milliseconds`() {
        assertEquals("2026-12-10T18:00:00.000Z", QobuzPlays.isoMillis(1_796_925_600_000L))
        assertEquals("2026-12-10T18:00:00.042Z", QobuzPlays.isoMillis(1_796_925_600_042L))
    }
}
