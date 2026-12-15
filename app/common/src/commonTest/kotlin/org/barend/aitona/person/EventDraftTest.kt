package org.barend.aitona.person

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class EventDraftTest {
    private val occupation = PersonEvent(5, code = "OCCU", attribute = "Organist", date = "1850", citations = 2)

    @Test
    fun startsFromTheStoredEvent() {
        val draft = EventDraft.of(1, occupation)
        assertEquals(EventEdit(id = 5, code = "OCCU", attribute = "Organist", date = "1850"), draft.edit)
        assertFalse(draft.isChanged)
        assertTrue(draft.hasValue)
        assertFalse(draft.copy(date = " 1850 ").isChanged)
        assertTrue(draft.copy(date = "1851").isChanged)
    }

    @Test
    fun aNewFamilyEventGetsAFamilyKind() {
        val draft = EventDraft.new(1)
        assertTrue(draft.isNew && draft.isChanged)
        assertEquals("BIRT", draft.code)
        val family = draft.forFamily(3)
        assertEquals(3, family.family)
        assertEquals("ENGA", family.code)                  // BIRT is no family event: the first one that is
        assertEquals("RESI", draft.copy(code = "RESI").forFamily(3).code)   // fits both: stays
        assertEquals("BIRT", family.forFamily(null).copy(code = "BIRT").code)
    }

    @Test
    fun anEventNeedsWhatItIs() {
        assertNotNull(EventDraft.new(1).copy(code = "EVEN").problem)
        assertNull(EventDraft.new(1).copy(code = "EVEN", type = "Graduation").problem)
    }

    @Test
    fun onlyAFamilyEventHasTheAgesOfThePartners() {
        val marriage = EventDraft.new(1).forFamily(3).copy(code = "MARR", husbandAge = "25y", wifeAge = "20y")
        assertEquals("25y", marriage.edit.husbandAge)
        assertNull(marriage.problem)
        assertNotNull(marriage.copy(wifeAge = "young").problem)
        val ofTheIndividual = marriage.forFamily(null)
        assertEquals("", ofTheIndividual.edit.husbandAge)
        assertNull(ofTheIndividual.problem)
    }

    @Test
    fun theKindFromThePicker() {
        val new = EventDraft.new(1)
        val families = listOf(3, 4)
        assertTrue(new.canBeOfIndividual && new.canBeOfFamily(families))
        assertFalse(new.canBeOfFamily(emptyList()))
        // A family kind takes a new event to the first family; an individual kind back
        val marriage = new.withKind("MARR", ofFamily = true, families)
        assertEquals(3, marriage.family)
        assertEquals(4, marriage.copy(family = 4).withKind("DIV", ofFamily = true, families).family)
        assertEquals(null, marriage.withKind("RESI", ofFamily = false, families).family)
        // A type of one's own comes with it
        assertEquals(EventEdit(code = "EVEN", type = "Graduation"), new.withKind("EVEN", ofFamily = false, families, "Graduation").edit)
        // A stored event stays where it is
        val stored = EventDraft.of(1, occupation)
        assertFalse(stored.canBeOfFamily(families))
        assertEquals(null, stored.withKind("RESI", ofFamily = true, families).family)
    }

    @Test
    fun thePickerShowsTheCommonKindsAndTheChosenOne() {
        assertEquals(listOf("BIRT", "BAPM", "EDUC", "GRAD", "OCCU", "RESI", "DEAT", "BURI", "CREM"), pickerCodes(INDIVIDUAL_EVENT_CODES, true, "BIRT"))
        assertTrue("TITL" in pickerCodes(INDIVIDUAL_EVENT_CODES, true, "TITL"))
        assertEquals(INDIVIDUAL_EVENT_CODES, pickerCodes(INDIVIDUAL_EVENT_CODES, false, "BIRT"))
    }

    @Test
    fun wrongGoesOnlyWhenChanged() {
        val draft = EventDraft.of(1, occupation.copy(wrong = true))
        assertTrue(draft.wrong)
        assertEquals(null, draft.edit.wrong)
        assertFalse(draft.isChanged)
        assertEquals(false, draft.copy(wrong = false).edit.wrong)
        assertTrue(draft.copy(wrong = false).isChanged)
        assertEquals(true, EventDraft.new(1).copy(wrong = true).edit.wrong)
    }
}
