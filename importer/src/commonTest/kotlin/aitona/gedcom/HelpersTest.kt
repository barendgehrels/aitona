package aitona.gedcom

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class HelpersTest {
    @Test
    fun idsFromXrefs() {
        val ids = IdSystem()
        assertEquals(33, ids.getId("@I33@"))
        assertEquals(33, ids.getId("@I33@"))
        assertEquals(12341234, ids.getId("@ND12341234@"))
        // Not numeric: max + 1
        assertEquals(12341235, ids.getId("@ABC@"))
        // Number already used by another XREF: max + 1
        assertEquals(12341236, ids.getId("@X33@"))
        assertEquals(12341237, ids.newId())
    }

    @Test
    fun idsAvoidExisting() {
        val ids = IdSystem(listOf(1, 2, 3))
        assertEquals(4, ids.getId("@I2@"))
        assertEquals(10, ids.getId("@I10@"))
    }

    @Test
    fun coordinates() {
        assertEquals(52.5, parseCoordinate("N52.5", CoordinateType.LATITUDE))
        assertEquals(-4.25, parseCoordinate("W4,25", CoordinateType.LONGITUDE))
        assertEquals(-4.25, parseCoordinate("4.25W", CoordinateType.LONGITUDE))
        assertEquals(52.5, parseCoordinate("52°30'0\"N", CoordinateType.LATITUDE))
        assertNull(parseCoordinate("N95", CoordinateType.LATITUDE))
        assertNull(parseCoordinate("abc", CoordinateType.LATITUDE))
    }

    @Test
    fun names() {
        assertEquals("Barend" to "Gehrels", splitName("Barend /Gehrels/"))
        assertNull(splitName("Barend Gehrels"))
        assertEquals("Barend Gehrels", withoutSlash("Barend /Gehrels/"))
        assertEquals("Barend Gehrels", withoutSlash("Barend/Gehrels/"))
    }

    @Test
    fun decoding() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte()) + "0 HEAD\n1 NAME Zoë".encodeToByteArray()
        assertEquals("0 HEAD\n1 NAME Zoë", TextDecoding.decode(bom))

        // ANSEL: combining diaeresis (0xE8) before the base letter, æ (0xB5)
        val ansel = "0 HEAD\n1 CHAR ANSEL\n0 @I1@ INDI\n1 NAME Zo".encodeToByteArray() +
            byteArrayOf(0xE8.toByte(), 'e'.code.toByte(), ' '.code.toByte(), 0xB5.toByte())
        assertEquals("0 HEAD\n1 CHAR ANSEL\n0 @I1@ INDI\n1 NAME Zoë æ", TextDecoding.decode(ansel))

        val ansi = "0 HEAD\n1 CHAR ANSI\n1 NAME Zo".encodeToByteArray() + byteArrayOf(0xEB.toByte())
        assertEquals("0 HEAD\n1 CHAR ANSI\n1 NAME Zoë", TextDecoding.decode(ansi))
    }

    @Test
    fun continuationLines() {
        val read = GedcomReader.read("0 @N1@ NOTE First\n1 CONC  part\n1 CONT Second\n1 CONT\n1 CONT Fourth\n0 TRLR")
        assertEquals(2, read.lines.size)
        assertEquals("NOTE First part\nSecond\n\nFourth", read.lines[0].afterCode)
    }
}
