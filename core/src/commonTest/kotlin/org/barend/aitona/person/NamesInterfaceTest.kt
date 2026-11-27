package org.barend.aitona.person

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

class NamesInterfaceTest {
    @Test
    fun partsOfGedcomNames() {
        assertEquals(NameParts("Johann Sebastian", "Bach", "Sr"), nameParts("Johann Sebastian /Bach/ Sr"))
        assertEquals(NameParts("", "Turner", ""), nameParts("/Turner/"))
        assertEquals(NameParts("John", "", ""), nameParts("John"))
        assertEquals(NameParts("John", "", ""), nameParts("John //"))
        assertEquals(NameParts("John", "Johnson", ""), nameParts("John /Johnson"))
    }

    @Test
    fun gedcomOfParts() {
        assertEquals("Johann Sebastian /Bach/ Sr", NameParts("Johann Sebastian", "Bach", "Sr").gedcom())
        assertEquals("/Turner/", NameParts("", "Turner", "").gedcom())
        assertEquals("John //", NameParts("John", "", "").gedcom())
        assertEquals("Johann Sebastian Bach Sr", NameParts("Johann Sebastian", "Bach", "Sr").plain())
        assertEquals(NameParts("John", "Johnson", "Jr"), NameEdit(given = " John ", surname = "Johnson ", suffix = " Jr").parts())
    }

    @Test
    fun problems() {
        assertNull(namesProblem(listOf(NameEdit(1, "John", "Johnson"), NameEdit(given = "Jonathan"))))
        assertNotNull(namesProblem(emptyList()))
        assertNotNull(namesProblem(listOf(NameEdit(1, "John"), NameEdit(1, "Jonathan"))))
        assertNotNull(namesProblem(listOf(NameEdit(suffix = "Sr"))))
        assertNotNull(namesProblem(listOf(NameEdit(given = "John", surname = "Brown / Green"))))
        assertNotNull(namesProblem(listOf(NameEdit(given = "John\nPiet"))))
        assertNotNull(namesProblem(listOf(NameEdit(given = "J".repeat(MAX_NAME_PART_LENGTH + 1)))))
    }
}
