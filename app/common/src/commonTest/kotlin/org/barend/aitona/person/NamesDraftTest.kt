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
    fun aNameMarkedWrong() {
        val draft = NamesDraft.of(person).markWrong(1, true)
        assertTrue(draft.isChanged)
        assertEquals(listOf(null, true), draft.edits.map { it.wrong })
        val stored = NamesDraft.of(person.copy(names = person.names.map { it.copy(wrong = it.id == 11) }))
        assertFalse(stored.isChanged)
        assertEquals(listOf(null, false), stored.markWrong(1, false).edits.map { it.wrong })
    }

    @Test
    fun theRecordGoesOnlyWhenChanged() {
        var draft = NamesDraft.of(person.copy(sex = "M", xrefId = "@I7@", rin = "12"))
        assertEquals(IndividualRecordEdit("M", "@I7@", "12"), draft.record)
        draft = draft.changeRecord { it.copy(xrefId = " I7 ") }   // the same id, written differently
        assertFalse(draft.isChanged)
        assertNull(draft.request().record)
        draft = draft.changeRecord { it.copy(sex = "F", resn = "privacy") }
        assertTrue(draft.isChanged)
        assertEquals(IndividualRecordEdit("F", " I7 ", "12", resn = "privacy"), draft.request().record)
        draft = draft.changeRecord { it.copy(xrefId = "I 7") }
        assertNotNull(draft.problem)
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

    @Test
    fun referencesAreChangedAddedAndRemoved() {
        val withRefns = person.copy(refns = listOf(PersonRefn("R17", "kate", 30), PersonRefn("B205", "ken1970", 31)))
        var draft = NamesDraft.of(withRefns)
        assertEquals(listOf(RefnEdit(30, "R17", "kate"), RefnEdit(31, "B205", "ken1970")), draft.refnEdits)
        assertNull(draft.request().refns)                  // unchanged: the service leaves them
        draft = draft.addRefn()
        assertTrue(draft.isChanged)
        assertNotNull(draft.problem)                       // the new reference is still empty
        draft = draft.changeRefn(draft.refns.last().key, value = "B1")
        draft = draft.changeRefn(draft.refns[1].key, type = "")
        draft = draft.removeRefn(draft.refns[0].key)
        assertNull(draft.problem)
        assertEquals(listOf(RefnEdit(31, "B205", ""), RefnEdit(null, "B1", "")), draft.request().refns)
        // The keys of names and references differ, so a new name doesn't collide with a reference
        assertEquals(draft.names.size + draft.refns.size, (draft.names.map { it.key } + draft.refns.map { it.key }).toSet().size)
    }

    @Test
    fun aChartShowsOneNameAndSomeoneCanBeLeftOut() {
        val stored = person.copy(
            useIn = "report",
            names = listOf(person.names[0], person.names[1].copy(useIn = "fan, family")),
        )
        var draft = NamesDraft.of(stored)
        assertEquals(listOf("fan", "family"), draft.names[1].useIn)
        assertNull(draft.request().useIn)
        assertNull(draft.edits[1].useIn)

        // Checking the main name for the fan moves the check from the other name
        draft = draft.check(draft.names[0].key, USE_FAN, true)
        assertEquals(listOf("fan"), draft.names[0].useIn)
        assertEquals(listOf("family"), draft.names[1].useIn)
        assertEquals(listOf("fan", "family"), draft.edits.map { it.useIn })
        assertTrue(draft.isChanged)
        assertNull(draft.problem)

        // Left out of the family chart; the word not known here stays
        draft = draft.show(USE_FAMILY, false)
        assertEquals("report, -family", draft.request().useIn)
        assertEquals(NamesDraft.of(stored).request().useIn, draft.show(USE_FAMILY, true).request().useIn)

        // Unchecking clears it
        assertEquals("", draft.check(draft.names[1].key, USE_FAMILY, false).edits[1].useIn)
    }
}
