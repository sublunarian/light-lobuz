package com.sublunar.amp.ui.screens

import org.junit.Assert.assertEquals
import org.junit.Test

class CatalogueBioTest {

    @Test
    fun keepsStyleDropsOtherTagsAndSplitsParagraphs() {
        val raw = "<p>First <i>album</i> came out <span>in 1999</span>.</p><p>Second line<br />goes on.</p>"
        assertEquals(listOf("First <i>album</i> came out in 1999.", "Second line<br>goes on."), bioParagraphs(raw))
    }

    @Test
    fun keepsLinksAndLinksBareAddresses() {
        val raw = "See <a href=\"https://example.com/a\" target=\"_blank\">this</a> and https://example.org/b."
        assertEquals(
            listOf("See <a href=\"https://example.com/a\">this</a> and <a href=\"https://example.org/b\">https://example.org/b</a>."),
            bioParagraphs(raw),
        )
    }

    @Test
    fun lastFmCreditIsItsOwnParagraphOrNothing() {
        val credit = "<a href=\"https://www.last.fm/music/X\">Read more on Last.fm</a>. User-contributed text is available."
        assertEquals(emptyList<String>(), bioParagraphs(credit))
        val withBio = bioParagraphs("A band from Leeds. $credit")
        assertEquals(2, withBio.size)
        assertEquals("A band from Leeds.", withBio.first())
    }

    @Test
    fun lineEndsAreBreaksAndBlankLinesParagraphs() {
        assertEquals(listOf("One<br>two", "Three"), bioParagraphs("One\ntwo\n\nThree"))
    }
}
