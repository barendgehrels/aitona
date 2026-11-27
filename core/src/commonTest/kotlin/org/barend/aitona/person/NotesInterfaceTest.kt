package org.barend.aitona.person

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class NotesInterfaceTest {
    @Test
    fun normalizedText() {
        assertEquals("One\n\nTwo", normalizedNoteText("\r\nOne  \r\n\r\nTwo\t\n\n"))
        assertEquals("  indented", normalizedNoteText("  indented"))
    }

    @Test
    fun problems() {
        assertNull(noteProblem(NoteEdit(text = "x")))
        assertNotNull(noteProblem(NoteEdit(text = " \n ")))
        assertNotNull(noteProblem(NoteEdit(text = "x".repeat(MAX_NOTE_LENGTH + 1))))
    }
}
