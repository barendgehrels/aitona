package org.barend.aitona.person

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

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
    fun theLabelOfAnAgeFollowsTheSexOfThePartner() {
        assertTrue(isHusbandAge(true, "M"))
        assertFalse(isHusbandAge(true, "F"))
        assertFalse(isHusbandAge(false, "F"))
        assertTrue(isHusbandAge(false, "M"))  // a man in the wife's place of a couple of men
        assertTrue(isHusbandAge(true, null))
        assertFalse(isHusbandAge(false, "U"))
    }

    @Test
    fun aRegisteredPartnershipIsAMarriageWithItsType() {
        assertTrue(isRegisteredPartnership("MARR", "registered partnership"))
        assertTrue(isRegisteredPartnership("MARR", " Registered Partnership "))
        assertFalse(isRegisteredPartnership("MARR", "religious"))
        assertFalse(isRegisteredPartnership("EVEN", "registered partnership"))
        assertFalse(isRegisteredPartnership("MARR", null))
    }

    @Test
    fun numericDatesBecomeGedcomDates() {
        assertEquals("15 MAY 1995", normalizedDate("15-05-1995"))
        assertEquals("1 JAN 1900", normalizedDate(" 01.01.1900 "))
        assertEquals("ABT 1850", normalizedDate("ABT  1850"))
        assertEquals("15-13-1995", normalizedDate("15-13-1995"))
        assertEquals("1771-1871", normalizedDate("1771-1871"))
    }

    @Test
    fun datesAndAgesAreCheckedWhileTyping() {
        val birth = EventEdit(code = "BIRT")
        assertNull(eventProblem(birth.copy(date = "15-05-1995", age = "42y 3m"), isFamilyEvent = false))
        assertNull(eventProblem(birth.copy(date = "(in the winter)"), isFamilyEvent = false))
        assertEquals(EditProblem.DATE_INVALID, eventProblem(birth.copy(date = "soon"), isFamilyEvent = false))
        assertEquals(EditProblem.AGE_INVALID, eventProblem(birth.copy(age = "old"), isFamilyEvent = false))
    }

    @Test
    fun aDateWrittenOtherwiseGetsTheGedcomWay() {
        assertEquals("ABT 1850", standardDate("abt 1850"))
        assertEquals("FROM 1771 TO 1871", standardDate("1771-1871"))
        assertEquals("ABT 1771", standardDate("C.1771"))
        assertNull(standardDate("15-05-1995"))      // the service writes it so itself
        assertNull(standardDate("ABT 1850"))
        assertNull(standardDate("soon"))
        assertNull(standardDate(""))
    }

    @Test
    fun bothADateAndAnAge() {
    }
}
