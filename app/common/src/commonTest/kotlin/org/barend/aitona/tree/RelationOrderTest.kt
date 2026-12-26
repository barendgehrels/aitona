package org.barend.aitona.tree

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class RelationOrderTest {
    @Test
    fun sortDatesWithAYearCountAsDates() {
        assertTrue(hasSortDate("18221002e"))
        assertTrue(hasSortDate("18280000a"))
        assertTrue(hasSortDate(" bc0044e"))
    }

    @Test
    fun missingOrCodeSortDatesDoNotCount() {
        assertFalse(hasSortDate(null))
        assertFalse(hasSortDate("0000"))
        assertFalse(hasSortDate("Z001"))
        assertFalse(hasSortDate("X0001"))
    }

    @Test
    fun datedItemsByDateThenTheRestInTheirOwnOrder() {
        // The ids as the tree lists them; "Z001" and null have no date
        val byId = mapOf(1 to null, 2 to "18500312e", 3 to "Z001", 4 to "18100101e", 5 to null, 6 to "18300704e")
        val sorted = byId.keys.toList().byDate { byId.getValue(it) }
        assertEquals(listOf(4, 6, 2, 1, 3, 5), sorted)
    }

    @Test
    fun bcDatesComeBeforeAd() {
        // Sort dates of BC years count down from 9999, with a leading space: they sort first
        val byId = mapOf(1 to "18000101e", 2 to " bc" + (9999 - 44).toString().padStart(4, '0') + "0101e")
        assertEquals(listOf(2, 1), byId.keys.toList().byDate { byId.getValue(it) })
    }
}
