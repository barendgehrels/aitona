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
        val written = draft.copy(text = "Emigrated", target = NoteTarget(family = 4))
        assertNull(written.problem)
        assertEquals(NoteEdit(null, 4, "Emigrated"), written.edit)
        assertEquals(NoteEdit(null, null, "At night", event = 7), NoteDraft.new(1, NoteTarget(event = 7)).copy(text = "At night").edit)
    }

    @Test
    fun changedOnlyWhenTheTextReallyChanged() {
        val draft = NoteDraft.of(1, NoteItem(PersonNote(30, "Organist\nin Weston", citations = 2, shared = true), NoteTarget()))!!
        assertFalse(draft.isChanged)
        assertFalse(draft.copy(text = "Organist  \r\nin Weston\n").isChanged)
        assertTrue(draft.copy(text = "Organist in Weston").isChanged)
        assertEquals(2, draft.citations)
        assertTrue(draft.shared)
        assertNull(NoteDraft.of(1, NoteItem(PersonNote(text = "without id"), NoteTarget())))
    }

    @Test
    fun allNotesInGroups() {
        val person = PersonResponse(
            1,
            names = listOf(PersonName(10, notes = listOf(PersonNote(5, "On the name")))),
            events = listOf(PersonEvent(20, "BIRT", notes = listOf(PersonNote(6, "At home"), PersonNote(7, "At night")))),
            notes = listOf(PersonNote(1, "Own"), PersonNote(2, "Own too"), PersonNote(3, "Of the family", family = 4)),
        )
        val items = allNotes(person)
        assertEquals(listOf(1, 2, 3, 5, 6, 7), items.map { it.note.id })
        assertEquals(NoteTarget(event = 20), items.last().target)
        assertTrue(canMove(items, 1, up = true))
        assertFalse(canMove(items, 1, up = false))   // the next is the family's
        assertFalse(canMove(items, 3, up = true))
        assertTrue(canMove(items, 4, up = false))
        assertEquals(
            listOf(NoteTarget(), NoteTarget(family = 4), NoteTarget(name = 10), NoteTarget(event = 20)),
            noteTargets(person, listOf(4)),
        )
    }
}
