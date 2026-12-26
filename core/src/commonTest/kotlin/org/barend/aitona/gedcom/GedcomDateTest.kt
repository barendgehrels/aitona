package org.barend.aitona.gedcom

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GedcomDateTest {
    private fun sort(s: String) = gedcomDateToSortDate(parseGedcomDate(s))

    @Test
    fun exactDates() {
        assertEquals("19660615e" to "", sort("15 JUN 1966"))
        assertEquals("19660600e" to "", sort("Jun 1966"))
        assertEquals("19660000e" to "", sort("1966"))
        assertEquals("19660615e" to "", sort("15 June 1966"))
    }

    @Test
    fun qualifiers() {
        assertEquals("18280000a", sort("BEF 1828").first)
        assertEquals("18280000m", sort("AFT 1828").first)
        assertEquals("18280000f", sort("ABT 1828").first)
        assertEquals("18280000f", sort("C.1828").first)
        assertEquals("18280000g", sort("EST 1828").first)
        assertEquals("18280000h", sort("CAL 1828").first)
        assertEquals("19950000i", sort("INT 1995 (from estimated age)").first)
        assertEquals("18280000b", sort("TO 1828").first)
        assertEquals("18280000j", sort("FROM 1828").first)
    }

    @Test
    fun ranges() {
        // A first date without a year is in the year of the second one
        val between = parseGedcomDate("BET 15 JUN AND 28 SEP 1592")
        assertEquals(SimpleDate(true, false, 15, 6, 1592), between.date)
        assertEquals(SimpleDate(true, false, 28, 9, 1592), between.date2)
        val fromToInYear = parseGedcomDate("FROM 15 JUN TO 28 SEP 1592")
        assertEquals(SimpleDate(true, false, 15, 6, 1592), fromToInYear.date)
        assertEquals(SimpleDate(true, false, 28, 9, 1592), fromToInYear.date2)
        assertEquals(SimpleDate(true, false, 0, 6, 1592), parseGedcomDate("BET JUN AND SEP 1592").date)
        // Not a day of that month: no date
        assertFalse(parseGedcomDate("BET 31 JUN AND 28 SEP 1592").date.hasDate)
        assertEquals("18200100k" to "18251200", sort("BET JAN 1820 AND DEC 1825"))
        val fromTo = parseGedcomDate("FROM Jan 1820 TO DEC 1825")
        assertTrue(fromTo.has(DateCode.FROM_TO))
        assertEquals("18200100e" to "18251200", gedcomDateToSortDate(fromTo))
        // Legacy: 1771-1871
        assertEquals("17710000e" to "18710000", sort("1771-1871"))
    }

    @Test
    fun unsureAndBc() {
        assertTrue(parseGedcomDate("1828?").has(DateCode.UNSURE))
        val bc = parseGedcomDate("44 B.C.")
        assertTrue(bc.date.bc)
        assertEquals(" bc99550000e", gedcomDateToSortDate(bc).first)
        assertEquals("17120000e", sort("1712/13").first)
    }

    @Test
    fun invalidDates() {
        assertFalse(parseGedcomDate("31 FEB 1900").date.hasDate)
        assertFalse(parseGedcomDate("someday").date.hasDate)
        assertTrue(parseGedcomDate("29 FEB 2000").date.hasDate)
        assertFalse(parseGedcomDate("29 FEB 1900").date.hasDate)
    }

    @Test
    fun ages() {
        assertEquals(GedcomAge(AgeCode.CHILD), parseAge("CHILD"))
        assertEquals(GedcomAge(year = 25, month = 3, day = -99), parseAge("25y 3m"))
        assertEquals(42, parseAge("> 42")?.year)
        assertNull(parseAge("3m 25y"))
        assertNull(parseAge("old"))
    }

    @Test
    fun sortDateFromBirthAndAge() {
        val birth = parseGedcomDate("31 JAN 1900")
        assertEquals("19250228e", dateAgeToSortDate("OCCU", "", "25y 1m", false, birth))
        assertEquals("19000210e", dateAgeToSortDate("OCCU", "", "10d", false, birth))
        assertEquals("y025m000d000", dateAgeToSortDate("OCCU", "", "25y", false, GedcomDate.NONE))
        assertEquals("Z001", dateAgeToSortDate("DEAT", "", "", false, GedcomDate.NONE))
        assertEquals("Z1000", dateAgeToSortDate("DEAT", "", "", true, GedcomDate.NONE))
    }
}
