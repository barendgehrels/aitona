package org.barend.aitona.gedcom

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class AgeFitsBirthTest {
    @Test
    fun anAgeThatFitsTheBirthDate() {
        // 42 years on 15 MAY 1850 is a birth between 16 MAY 1807 and 15 MAY 1808
        assertEquals(true, ageFitsBirth("15 MAY 1850", "42y", "15 MAY 1808"))
        assertEquals(true, ageFitsBirth("15 MAY 1850", "42y", "16 MAY 1807"))
        assertEquals(true, ageFitsBirth("15 MAY 1850", "42y", "1807"))
        assertEquals(true, ageFitsBirth("15 MAY 1850", "42y 3m 2d", "13 FEB 1808"))
    }

    @Test
    fun anAgeThatDoesNotFitTheBirthDate() {
        assertEquals(false, ageFitsBirth("15 MAY 1850", "42y", "1 JAN 1800"))
        assertEquals(false, ageFitsBirth("15 MAY 1850", "42y", "1820"))
        assertEquals(false, ageFitsBirth("15 MAY 1850", "42y 3m 2d", "14 FEB 1808"))
    }

    @Test
    fun nothingToCompareIsNull() {
        assertNull(ageFitsBirth("15 MAY 1850", "42y", null))
        assertNull(ageFitsBirth("15 MAY 1850", "42y", ""))
        assertNull(ageFitsBirth("15 MAY 1850", "", "1808"))
        assertNull(ageFitsBirth("", "42y", "1808"))
        assertNull(ageFitsBirth("15 MAY 1850", "CHILD", "1808"))
    }
}
