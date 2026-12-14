package org.barend.aitona.person

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class UseInTest {
    @Test
    fun parsedAndFormatted() {
        assertEquals(listOf("fan", "-family"), parseUseIn(" Fan,-family  fan"))
        assertEquals(emptyList(), parseUseIn(null))
        assertEquals("fan, -family", formatUseIn(listOf("fan", "-family")))
        assertNull(formatUseIn(emptyList()))
    }

    @Test
    fun validWords() {
        assertTrue(isValidUseIn(listOf("fan", "-family", "report_2")))
        assertFalse(isValidUseIn(listOf("2fan")))
        assertFalse(isValidUseIn(listOf("fan!")))
        assertFalse(isValidUseIn(listOf("fan", "-fan")))
    }

    @Test
    fun checkedAndLeftOut() {
        val words = listOf("fan", "-family", "report")
        assertTrue(words.isUsedIn(USE_FAN))
        assertTrue(words.isLeftOutOf(USE_FAMILY))
        assertFalse(words.isUsedIn(USE_FAMILY))
        assertEquals(listOf("-family", "report"), words.withUse(USE_FAN, false))
        assertEquals(listOf("fan", "report", "-family"), words.withLeftOut(USE_FAMILY, false).withLeftOut(USE_FAMILY, true))
    }

    @Test
    fun aChartShowsOneName() {
        val names = listOf(NameEdit(given = "John", useIn = "fan"), NameEdit(given = "J.", useIn = "fan, family"))
        assertEquals(EditProblem.NAME_USE_TWICE, namesProblem(names))
        assertNull(namesProblem(listOf(NameEdit(given = "John", useIn = "-fan"), NameEdit(given = "J.", useIn = "-fan"))))
        assertEquals(EditProblem.USE_IN_INVALID, namesProblem(listOf(NameEdit(given = "John", useIn = "f an!"))))
    }
}
