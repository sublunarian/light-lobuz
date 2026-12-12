package com.sublunar.lobuz.source.qobuz

import java.io.IOException
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlinx.coroutines.runBlocking

/** Reports that can't go are kept and sent later, oldest first; ones Qobuz turns down are dropped. */
class QobuzOutboxTest {

    private fun report(path: String) = QobuzOutbox.Pending("u1", path, form = "{}", atMs = System.currentTimeMillis())

    @Test
    fun `a failed report waits and goes first next time`() = runBlocking {
        QobuzOutbox.attach(Files.createTempDirectory("outbox").toFile())
        val sent = mutableListOf<String>()
        var online = false
        val deliver: suspend (QobuzOutbox.Pending) -> Unit = {
            if (!online) throw IOException("no signal")
            sent += it.path
        }
        QobuzOutbox.send(report("a"), deliver)
        QobuzOutbox.send(report("b"), deliver)
        assertEquals(emptyList(), sent)

        online = true
        QobuzOutbox.send(report("c"), deliver)
        assertEquals(listOf("a", "b", "c"), sent)

        QobuzOutbox.send(report("d"), deliver)
        assertEquals(listOf("a", "b", "c", "d"), sent)
    }

    @Test
    fun `a report Qobuz turns down is dropped`() = runBlocking {
        QobuzOutbox.attach(Files.createTempDirectory("outbox").toFile())
        val sent = mutableListOf<String>()
        QobuzOutbox.send(report("bad")) { throw QobuzException("Qobuz said 400", 400) }
        QobuzOutbox.flush("u1") { sent += it.path }
        assertEquals(emptyList(), sent)
    }
}
