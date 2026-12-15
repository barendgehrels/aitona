package org.barend.aitona.person

import kotlin.test.Test
import kotlin.test.assertEquals

class ShortenNoteTest {
    @Test
    fun shortNoteIsUnchanged() {
        assertEquals("A short note", shortenNote("A short note"))
    }

    @Test
    fun eightyCharactersIsUnchanged() {
        val text = "a".repeat(80)
        assertEquals(text, shortenNote(text))
    }

    @Test
    fun longNoteIsCutAtEightyAndGetsEllipsis() {
        val text = "b".repeat(80) + "c".repeat(20)
        assertEquals("b".repeat(80) + "...", shortenNote(text))
    }
}
