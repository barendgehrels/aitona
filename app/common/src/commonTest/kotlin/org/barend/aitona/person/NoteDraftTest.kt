package org.barend.aitona.person

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NoteDraftTest {
    @Test
    fun newNote() {
        val draft = NoteDraft.new(1)
        assertTrue(draft.isNew)
        assertNotNull(draft.problem)
        val written = draft.copy(text = "Emigrated", family = 4)
        assertNull(written.problem)
        assertEquals(NoteEdit(null, 4, "Emigrated"), written.edit)
    }

    @Test
    fun changedOnlyWhenTheTextReallyChanged() {
        val draft = NoteDraft.of(1, PersonNote(30, "Organist\nin Weston", citations = 2, shared = true))!!
        assertFalse(draft.isChanged)
        assertFalse(draft.copy(text = "Organist  \r\nin Weston\n").isChanged)
        assertTrue(draft.copy(text = "Organist in Weston").isChanged)
        assertEquals(2, draft.citations)
        assertTrue(draft.shared)
        assertNull(NoteDraft.of(1, PersonNote(text = "without id")))
    }
}
