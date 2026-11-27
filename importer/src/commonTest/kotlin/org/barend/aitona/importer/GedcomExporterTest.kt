package org.barend.aitona.importer

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GedcomExporterTest {
    private val gedcom = """
        0 HEAD
        1 SOUR TEST
        1 CHAR UTF-8
        0 @I1@ INDI
        1 NAME John /Johnson/ Sr
        2 GIVN Jonathan
        2 NICK Johnny
        2 SOUR @S1@
        3 PAGE p. 12
        2 NOTE A note on the name
        1 NAME Jonathan /Jonson/
        1 SEX M
        1 RIN 77
        1 RFN 12
        1 AFN ABC
        1 RESN privacy
        1 BIRT
        2 TYPE Home birth
        2 DATE 2 OCT 1822
        2 PLAC Weston, Madison, Connecticut
        3 FORM City, County, State
        3 MAP
        4 LATI N41.2
        4 LONG W73.380556
        3 NOTE On the place
        3 SOUR @S1@
        2 ADDR Main Street 1
        3 CONT Weston
        3 ADR1 Main Street 1
        3 CITY Weston
        3 MAP
        4 LATI S0.0001
        4 LONG E0.5
        3 NOTE On the address
        2 PHON 555-1234
        2 NOTE Born at home
        2 SOUR @S1@
        3 PAGE Entry 15
        3 EVEN BIRT
        4 ROLE Godfather
        3 DATA
        4 DATE 3 OCT 1822
        4 TEXT Born the day before,
        4 TEXT to John and Mary.
        3 QUAY 3
        3 OBJE
        4 FILE certificate.jpg
        5 FORM jpg
        4 TITL Birth certificate
        3 NOTE On the citation
        2 OBJE @O1@
        1 OCCU Organist
        2 DATE FROM 1850 TO 1860
        2 AGE 28y
        1 DEAT Y
        2 CAUS Old age
        2 AGNC Town hall
        1 ADOP
        2 FAMC @F2@
        3 ADOP BOTH
        1 ADDR Kerkstraat 2
        2 CITY Utrecht
        1 FAMS @F1@
        2 NOTE On being a husband
        1 FAMC @F2@
        2 PEDI adopted
        2 NOTE On being adopted
        1 ASSO @I3@
        2 RELA Godfather
        2 SOUR @S1@
        1 ALIA @I3@
        1 OBJE @O1@
        1 NOTE @N1@
        1 NOTE (Research):Look in the church books of Weston, and in those of the villages around it, such as Easton, Redding and Wilton, for the years 1820 to 1825. They are in the state library, which is open on weekdays.
        2 CONT
        2 CONT A second paragraph.
        1 SOUR Family bible
        2 PAGE First page
        1 REFN 1234
        2 TYPE user
        1 EMAIL jan@example.org
        1 CHAN
        2 DATE 28 AUG 2002
        3 TIME 10:15:00
        0 @I2@ INDI
        1 NAME Mary /Smith/
        1 SEX F
        1 FAMS @F1@
        0 @I3@ INDI
        1 NAME /Turner/
        1 FAMC @F1@
        0 @F1@ FAM
        1 HUSB @I1@
        1 WIFE @I2@
        1 CHIL @I3@
        1 MARR
        2 DATE 1850
        2 HUSB
        3 AGE 27
        2 WIFE
        3 AGE 22
        1 RIN 5
        1 NOTE On the family
        1 SOUR @S1@
        1 REFN F-5
        1 OBJE @O1@
        1 CHAN
        2 DATE 1 JAN 2000
        0 @F2@ FAM
        1 CHIL @I1@
        0 @S1@ SOUR
        1 TITL Church book
        2 CONT of Weston
        1 ABBR CB
        1 AUTH The minister
        1 PUBL Weston, 1800
        1 TEXT Some text
        1 DATA
        2 EVEN BIRT, DEAT
        3 DATE FROM 1800 TO 1900
        3 PLAC Weston
        2 AGNC The church
        1 REPO @R1@
        2 CALN 123
        3 MEDI Book
        2 CALN 456
        2 NOTE On the repository
        1 RIN 99
        1 NOTE On the source
        1 OBJE @O1@
        1 REFN S-1
        0 @R1@ REPO
        1 NAME State library
        1 ADDR Library Street 1
        2 CITY Hartford
        1 PHON 555-9999
        1 NOTE On the library
        1 REFN R-1
        0 @O1@ OBJE
        1 FILE photos/jan.jpg
        2 FORM jpg
        1 TITL John
        1 NOTE On the photo
        1 REFN O-1
        0 @N1@ NOTE A note record
        1 CONT with two lines
        0 TRLR
    """.trimIndent()

    @Test
    fun exportImportsAsTheSameData() {
        val first = GedcomImporter(ImportOptions(markTag = "first")).import(gedcom)
        assertEquals(emptyList(), first.messages.filter { "not supported" in it || "not interpreted" in it })
        val exported = RoundTrip.export(first.database)
        val second = GedcomImporter(ImportOptions(markTag = "second")).import(exported)
        assertEquals(listOf("Line ${exported.lines().indexOf("0 @SUBM1@ SUBM") + 1}, not supported: 0 @SUBM1@ SUBM"), second.messages)
        assertEquals(emptyList(), RoundTrip.differences(first.database, second.database))
        // Once exported, the file stays the same
        assertEquals(exported, RoundTrip.export(second.database))
    }

    @Test
    fun linesOfTheFile() {
        val exported = RoundTrip.export(GedcomImporter().import(gedcom).database)
        val lines = exported.lines()
        assertEquals(listOf("0 HEAD", "1 SOUR AITONA", "2 NAME Aitona", "1 DATE 6 DEC 2026"), lines.take(4))
        assertTrue("1 CHAR UTF-8" in lines)
        assertEquals("0 TRLR", lines.last { it.isNotEmpty() })
        // GIVN only where it differs from the name itself; the role between brackets
        assertTrue("2 GIVN Jonathan" in lines)
        assertTrue(lines.none { it == "2 SURN Johnson" })
        assertTrue("4 ROLE (Godfather)" in lines)
        // The inline source became a record
        assertTrue(lines.any { it.matches(Regex("""0 @S\d+@ SOUR""")) && it != "0 @S1@ SOUR" })
        // Long lines are split, never next to a space; nothing longer than GEDCOM allows
        assertTrue(lines.any { it.startsWith("2 CONC ") })
        assertTrue(lines.all { it.length <= 255 })
        val note = lines.indexOfFirst { it.startsWith("1 NOTE (Research):") }
        assertTrue(!lines[note].endsWith(" ") && !lines[note + 1].startsWith("2 CONC  "))
        assertEquals("4 LATI S0.0001", lines.first { it.startsWith("4 LATI S") })
        assertTrue("2 CHAN" !in lines && "1 CHAN" in lines && "3 TIME 10:15:00" in lines)
    }

    @Test
    fun coordinates() {
        assertEquals("N52.1", coordinate(52.1, 'N', 'S'))
        assertEquals("W4.25", coordinate(-4.25, 'E', 'W'))
        assertEquals("E0.000001", coordinate(0.000001, 'E', 'W'))
        assertEquals("N10", coordinate(10.0, 'N', 'S'))
    }
}
