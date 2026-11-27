package org.barend.aitona.importer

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
        assertEquals("Johann Sebastian" to "Bach", splitName("Johann Sebastian /Bach/"))
        assertNull(splitName("Johann Bach"))
        assertEquals("Johann Bach", withoutSlash("Johann /Bach/"))
        assertEquals("Johann Bach", withoutSlash("Johann/Bach/"))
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
        // Another declared charset stays Windows-1252, as before
        val latin1 = "0 HEAD\n1 CHAR ISO-8859-1\n1 NAME Zo".encodeToByteArray() + byteArrayOf(0xEB.toByte())
        assertEquals("0 HEAD\n1 CHAR ISO-8859-1\n1 NAME Zoë", TextDecoding.decode(latin1))

        // No CHAR line and not UTF-8: ANSEL, the GEDCOM default (as in "No<0xE8>el")
        val undeclared = "0 HEAD\n0 @I1@ INDI\n1 NAME No".encodeToByteArray() +
            byteArrayOf(0xE8.toByte()) + "el".encodeToByteArray()
        assertEquals("0 HEAD\n0 @I1@ INDI\n1 NAME Noël", TextDecoding.decode(undeclared))
    }

    @Test
    fun continuationLines() {
        val read = GedcomReader.read("0 @N1@ NOTE First\n1 CONC  part\n1 CONT Second\n1 CONT\n1 CONT Fourth\n0 TRLR")
        assertEquals(2, read.lines.size)
        assertEquals("NOTE First part\nSecond\n\nFourth", read.lines[0].afterCode)
    }
}

class SqlLiteralTest {
    @Test
    fun literals() {
        assertEquals("NULL", SqlExport.sqlLiteral(null))
        assertEquals("42", SqlExport.sqlLiteral(42))
        assertEquals("'O''Brien'", SqlExport.sqlLiteral("O'Brien"))
        assertEquals("'a b'", SqlExport.sqlLiteral("a\u0000 b"))
        assertEquals("X'00ff10'", SqlExport.sqlLiteral(byteArrayOf(0, -1, 16)))
    }
}
