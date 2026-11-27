package org.barend.aitona.person

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class EventsInterfaceTest {
    @Test
    fun problems() {
        assertNull(eventProblem(EventEdit(code = "BIRT", date = "2 OCT 1822"), isFamilyEvent = false))
        assertNull(eventProblem(EventEdit(code = "MARR"), isFamilyEvent = true))
        assertNotNull(eventProblem(EventEdit(code = "MARR"), isFamilyEvent = false))
        assertNotNull(eventProblem(EventEdit(code = "BIRT"), isFamilyEvent = true))
        assertNotNull(eventProblem(EventEdit(code = "XYZ"), isFamilyEvent = false))
        assertNotNull(eventProblem(EventEdit(code = "EVEN"), isFamilyEvent = false))
        assertNull(eventProblem(EventEdit(code = "EVEN", type = "Graduation"), isFamilyEvent = false))
        assertNotNull(eventProblem(EventEdit(code = "BIRT", place = "Weston\nCT"), isFamilyEvent = false))
    }

    @Test
    fun numericDatesBecomeGedcomDates() {
        assertEquals("15 MAY 1995", normalizedDate("15-05-1995"))
        assertEquals("1 JAN 1900", normalizedDate(" 01.01.1900 "))
        assertEquals("ABT 1850", normalizedDate("ABT  1850"))
        assertEquals("15-13-1995", normalizedDate("15-13-1995"))
        assertEquals("1771-1871", normalizedDate("1771-1871"))
    }
}
