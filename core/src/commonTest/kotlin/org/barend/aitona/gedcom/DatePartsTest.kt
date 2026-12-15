package org.barend.aitona.gedcom

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DatePartsTest {
    @Test
    fun partsMakeTheGedcomDate() {
        assertEquals("15 MAY 1995", DateParts(first = DatePart(1995, 5, 15)).gedcom)
        assertEquals("ABT MAY 1850?", DateParts(DateModifier.ABOUT, unsure = true, first = DatePart(1850, 5)).gedcom)
        assertEquals("BET 1850 AND 1860", DateParts(DateModifier.BETWEEN, first = DatePart(1850), second = DatePart(1860)).gedcom)
        assertEquals("FROM 1 JAN 1900 TO 1905", DateParts(DateModifier.FROM_TO, first = DatePart(1900, 1, 1), second = DatePart(1905)).gedcom)
        assertEquals("", DateParts().gedcom)
    }

    @Test
    fun aRangeGoesForward() {
        assertTrue(DateParts(DateModifier.BETWEEN, first = DatePart(1850), second = DatePart(1860)).isValid)
        assertFalse(DateParts(DateModifier.BETWEEN, first = DatePart(1860), second = DatePart(1850)).isValid)
        assertFalse(DateParts(DateModifier.BETWEEN, first = DatePart(1850), second = DatePart(1850, 5)).isValid)
        assertFalse(DateParts(DateModifier.BETWEEN, first = DatePart(1850)).isValid)
        assertFalse(DateParts(first = DatePart(1850, 2, 30)).isValid)
        assertTrue(DateParts(first = DatePart(1852, 2, 29)).isValid)
    }

    @Test
    fun aDateInParts() {
        assertEquals(DateParts(), DateParts.of(" "))
        assertEquals(DateParts(DateModifier.BEFORE, first = DatePart(1900, 10, 2)), DateParts.of("bef 2 oct 1900"))
        assertEquals(DateParts(DateModifier.FROM_TO, first = DatePart(1771), second = DatePart(1871)), DateParts.of("1771-1871"))
        assertEquals(DateParts(unsure = true, first = DatePart(1828)), DateParts.of("1828?"))
        for (text in listOf("(in the winter)", "INT 1850 (from her age)", "44 B.C.", "@#DJULIAN@ 1700", "soon")) {
            assertNull(DateParts.of(text), text)
        }
        for (text in listOf("ABT MAY 1850?", "BET 1850 AND 1860", "FROM 1 JAN 1900 TO 1905", "EST 1800", "CAL 1801", "TO 1900")) {
            assertEquals(text, DateParts.of(text)?.gedcom)
        }
    }

    @Test
    fun theBirthDateOfAnAge() {
        assertEquals("BET 16 MAY 1807 AND 15 MAY 1808", birthDateFromAge("15 MAY 1850", "42y"))
        assertEquals("BET 16 MAY 1807 AND 15 MAY 1808", birthDateFromAge("15 MAY 1850", "42"))
        assertEquals("BET 16 JAN 1808 AND 15 FEB 1808", birthDateFromAge("15 MAY 1850", "42y 3m"))
        assertEquals("13 FEB 1808", birthDateFromAge("15 MAY 1850", "42y 3m 2d"))
        assertEquals("BET 1807 AND 1808", birthDateFromAge("1850", "42y"))
        assertEquals("ABT 1808", birthDateFromAge("ABT 1850", "42y"))
        assertEquals("29 FEB 1848", birthDateFromAge("29 FEB 1852", "4y 0m 0d"))
        assertEquals("28 FEB 1851", birthDateFromAge("29 FEB 1852", "1y 0m 0d"))
        for ((date, age) in listOf("" to "42y", "1850" to "", "1850" to "CHILD", "BEF 1850" to "42y", "BET 1850 AND 1860" to "4y", "x" to "4y")) {
            assertNull(birthDateFromAge(date, age), "$date $age")
        }
    }
}
