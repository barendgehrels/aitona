package org.barend.aitona.tree

import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class TreeInterfaceTest {
    @Test
    fun yearOfSortDate() {
        assertEquals(1822, sortDateYear("18221002e"))
        assertEquals(1828, sortDateYear("18280000a"))
        assertNull(sortDateYear(" bc99550000e"))
        assertNull(sortDateYear("Z001"))
        assertNull(sortDateYear("0000"))
        assertNull(sortDateYear(null))
    }

    /** The service sends JSON made by SQLite: nulls for missing values, and true/false for adopted */
    @Test
    fun decodesTheServiceShape() {
        val json = """{"individuals":[{"id":1,"name":"Veit Bach","surname":"Bach","sex":"M",
            "birth":{"date":"1550","sortDate":"15500000e","place":null},"death":null}],
            "families":[{"id":1,"husband":1,"wife":null,"children":[{"id":2,"adopted":false}]}]}"""
        val tree = Json.decodeFromString<TreeResponse>(json)
        assertEquals("Veit Bach", tree.individuals.single().name)
        assertEquals(1550, sortDateYear(tree.individuals.single().birth?.sortDate))
        assertNull(tree.families.single().wife)
        assertEquals(listOf(TreeChild(2)), tree.families.single().children)
    }
}
