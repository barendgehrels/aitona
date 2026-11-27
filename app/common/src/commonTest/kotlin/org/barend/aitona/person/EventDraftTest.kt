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
}
