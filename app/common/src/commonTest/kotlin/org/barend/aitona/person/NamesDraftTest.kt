package org.barend.aitona.person

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class NamesDraftTest {
    private val person = PersonResponse(
        7,
        names = listOf(
            PersonName(id = 10, gedcom = "John /Johnson/", name = "John Johnson"),
            PersonName(id = 11, gedcom = "Jonathan /Johnson/ Sr", name = "Jonathan Johnson Sr", citations = 2),
        ),
    )

    @Test
    fun startsFromTheStoredNames() {
        val draft = NamesDraft.of(person)
        assertEquals(listOf(NameEdit(10, "John", "Johnson"), NameEdit(11, "Jonathan", "Johnson", "Sr")), draft.edits)
        assertEquals(2, draft.names[1].citations)
        assertFalse(draft.isChanged)
        assertNull(draft.problem)
    }

    @Test
    fun changeAddMoveAndRemove() {
        var draft = NamesDraft.of(person)
        draft = draft.change(draft.names[0].key, given = "John Henry")
        draft = draft.add()
        val added = draft.names.last().key
        assertNotNull(draft.problem)                       // the new name is still empty
        draft = draft.change(added, given = "Johnny", surname = "Johnson")
        draft = draft.move(added, -2)                      // to the top: the main name
        draft = draft.remove(draft.names.first { it.id == 11 }.key)
        assertEquals(listOf(NameEdit(null, "Johnny", "Johnson"), NameEdit(10, "John Henry", "Johnson")), draft.edits)
        assertEquals(NamesRequest(7, draft.edits), draft.request())
        assertEquals(2, draft.removedCitations)
        assertTrue(draft.isChanged)
        assertNull(draft.problem)
    }

    @Test
    fun theLastNameStaysAndMovesStopAtTheEnds() {
        var draft = NamesDraft.of(person)
        draft = draft.remove(draft.names[0].key)
        assertFalse(draft.canRemove)
        assertEquals(draft, draft.remove(draft.names[0].key))
        val two = NamesDraft.of(person)
        assertEquals(two, two.move(two.names[0].key, -1))
        assertEquals(two, two.move(two.names[1].key, +1))
    }

    @Test
    fun onlySpacesIsNoChange() {
        val draft = NamesDraft.of(person)
        assertFalse(draft.change(draft.names[0].key, given = " John ").isChanged)
    }
}
