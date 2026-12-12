package com.sublunar.lobuz.source

import com.sublunar.lobuz.data.MusicSource
import com.sublunar.lobuz.data.SourceKind
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs

/**
 * The ways to add a source, as Add Source and the first-run screen both show
 * them. Lobuz offers Qobuz alone: the other kinds stay known, so code
 * shared with Lobuz keeps working, but none of them can be added.
 */
class AddEntriesTest {

    @Test
    fun `with no sources, Qobuz alone, opening its sign-in`() {
        val entries = Providers.addEntries(emptyList())
        assertEquals(listOf("Qobuz"), entries.map { it.label })
        entries.forEach { assertIs<AddAction.OpenScreen>(it.action) }
    }

    @Test
    fun `one Qobuz account at a time, and nothing else to add`() {
        val qobuz = MusicSource("q", SourceKind.QOBUZ, "Qobuz", token = "t", userId = "1")
        val server = MusicSource("s", SourceKind.SUBSONIC, "Navidrome", baseUrl = "https://music.example")
        assertEquals(emptyList(), Providers.addEntries(listOf(qobuz)).map { it.label })
        assertEquals(listOf("Qobuz"), Providers.addEntries(listOf(server)).map { it.label })
    }
}
