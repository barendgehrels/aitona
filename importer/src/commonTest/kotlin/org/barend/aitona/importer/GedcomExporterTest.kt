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
        2 TYPE aka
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
        assertTrue("2 TYPE aka" in lines)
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

    /** GEDCOM 5.5.1 has sources only in a note or object record: other programs drop them elsewhere */
    @Test
    fun notesAndObjectsWithSourcesBecomeRecords() {
        val first = GedcomImporter().import(
            """
            0 @I1@ INDI
            1 NAME Mary /Smith/
            1 NOTE Born at home
            2 SOUR @S1@
            3 PAGE p. 4
            1 NOTE A plain note
            1 NOTE @N7@
            2 SOUR @S1@
            1 OBJE
            2 FILE wedding.jpg
            2 TITL Wedding
            2 SOUR @S1@
            1 OBJE
            2 FILE plain.jpg
            0 @N7@ NOTE Sources in the record
            1 SOUR @S1@
            2 PAGE p. 9
            0 @S1@ SOUR
            1 TITL Church book
            0 TRLR
            """.trimIndent(),
        ).database
        assertEquals(3, first.count(Schema.LINK_NOTE_CIT))
        assertEquals(1, first.count(Schema.LINK_OBJE_CIT))
        val exported = RoundTrip.export(first)
        val lines = exported.lines()
        // Pointers without sub lines; the records have the sources
        val born = lines.single { it.matches(Regex("""0 @N\d+@ NOTE Born at home""")) }
        assertEquals(listOf("1 SOUR @S1@", "2 PAGE p. 4"), lines.subList(lines.indexOf(born) + 1, lines.indexOf(born) + 3))
        assertTrue("1 NOTE A plain note" in lines)
        assertTrue("1 NOTE @N7@" in lines && lines[lines.indexOf("1 NOTE @N7@") + 1].startsWith("0 "))
        val wedding = lines.indexOfFirst { it.matches(Regex("""0 @O\d+@ OBJE""")) }
        assertEquals(listOf("1 FILE wedding.jpg"), lines.subList(wedding + 1, wedding + 2))
        assertTrue(lines.none { it.startsWith("2 SOUR") })
        assertTrue("2 FILE plain.jpg" in lines)
        // And it imports as the same data
        val second = GedcomImporter().import(exported).database
        assertEquals(emptyList(), RoundTrip.differences(first, second))
        assertEquals(exported, RoundTrip.export(second))
    }

    @Test
    fun notesAndCitationsKeepTheirOrder() {
        val db = GedcomImporter().import(
            """
            0 @I1@ INDI
            1 NAME Mary /Smith/
            2 TYPE maiden
            1 NOTE First
            1 NOTE Second
            0 @I2@ INDI
            1 NOTE Third
            0 TRLR
            """.trimIndent(),
        ).database
        assertEquals("maiden", db.rows(Schema.NAME).single()["gcTYPE"])
        assertEquals(listOf(1, 2, 1), db.rows(Schema.LINK_INDI_NOTE).map { it[COLUMN_SEQ] })
        // The export follows seq, not the order of the rows
        db.rows(Schema.LINK_INDI_NOTE)[0][COLUMN_SEQ] = 3
        val lines = RoundTrip.export(db).lines()
        assertTrue(lines.indexOf("1 NOTE Second") < lines.indexOf("1 NOTE First"))
    }

    @Test
    fun portraits() {
        val gedcom = """
            0 @I1@ INDI
            1 NAME John /Johnson/
            1 OBJE @O1@
            2 _PRIM Y
            2 _CROP
            3 LEFT 22.5
            3 TOP 10
            3 WIDTH 30
            3 HEIGHT 40
            1 OBJE @O2@
            2 _PRIM Y
            0 @I2@ INDI
            1 NAME Mary /Smith/
            1 OBJE @O1@
            2 _PRIM N
            0 @O1@ OBJE
            1 FILE photos/wedding.jpg
            0 @O2@ OBJE
            1 FILE photos/john.jpg
            0 TRLR
        """.trimIndent()
        val first = GedcomImporter().import(gedcom)
        assertEquals(emptyList(), first.messages)
        // Only John's first portrait counts; the crop in parts of the image
        val links = first.database.rows(Schema.LINK_INDI_OBJE)
        assertEquals(listOf(1, null, null), links.map { it["is_portrait"] })
        assertEquals(listOf(0.225, 0.1, 0.3, 0.4), listOf("crop_x", "crop_y", "crop_w", "crop_h").map { links[0][it] })

        val exported = RoundTrip.export(first.database)
        val lines = exported.lines()
        val at = lines.indexOf("2 _PRIM Y")
        assertEquals(
            listOf("1 OBJE @O1@", "2 _PRIM Y", "2 _CROP", "3 LEFT 22.5", "3 TOP 10", "3 WIDTH 30", "3 HEIGHT 40", "1 OBJE @O2@"),
            lines.subList(at - 1, at + 7),
        )
        assertEquals(1, lines.count { it == "2 _PRIM Y" })
        assertEquals(emptyList(), RoundTrip.differences(first.database, GedcomImporter().import(exported).database))
    }

    @Test
    fun aCropOutsideTheImageIsLeftOut() {
        val db = GedcomImporter().import(
            """
            0 @I1@ INDI
            1 OBJE @O1@
            2 _PRIM Y
            2 _CROP
            3 LEFT 80
            3 TOP 0
            3 WIDTH 30
            3 HEIGHT 40
            0 @O1@ OBJE
            1 FILE a.jpg
            0 TRLR
            """.trimIndent(),
        ).database
        val link = db.rows(Schema.LINK_INDI_OBJE).single()
        assertEquals(1, link["is_portrait"])
        assertEquals(null, link["crop_x"])
    }

    @Test
    fun percents() {
        assertEquals("22.5", percent(0.225))
        assertEquals("10", percent(0.1))
        assertEquals("33.33", percent(1.0 / 3))
        assertEquals("0", percent(0.0))
        assertEquals("100", percent(1.0))
    }

    @Test
    fun coordinates() {
        assertEquals("N52.1", coordinate(52.1, 'N', 'S'))
        assertEquals("W4.25", coordinate(-4.25, 'E', 'W'))
        assertEquals("E0.000001", coordinate(0.000001, 'E', 'W'))
        assertEquals("N10", coordinate(10.0, 'N', 'S'))
    }

    @Test
    fun whereRecordsAreUsed() {
        val gedcom = """
            0 @I1@ INDI
            1 NAME John /Johnson/
            1 NAME J. /Johnson/
            2 TYPE aka
            2 _USE Fan,family
            1 _USE -family
            1 BIRT
            2 DATE 1850
            2 _USE -family
            1 NOTE Inline
            2 _USE report
            1 NOTE @N1@
            0 @N1@ NOTE A record
            1 _USE -report
            0 @N2@ NOTE Another record
            0 @I2@ INDI
            1 NOTE @N2@
            2 _USE fan
            1 _USE wrong!, fan
            0 TRLR
        """.trimIndent()
        val first = GedcomImporter().import(gedcom)
        assertEquals(emptyList(), first.messages)
        val db = first.database
        assertEquals(listOf("-family", "fan"), db.rows(Schema.INDI).map { it[COLUMN_USE_IN] })
        assertEquals(listOf(null, "fan, family"), db.rows(Schema.NAME).map { it[COLUMN_USE_IN] })
        assertEquals("-family", db.rows(Schema.EVEN).single()[COLUMN_USE_IN])
        // A note record's _USE, also from under a pointer before the record
        assertEquals(
            mapOf<Any?, Any?>("Inline" to "report", "A record" to "-report", "Another record" to "fan"),
            db.rows(Schema.NOTE).associate { it["gcNote"] to it[COLUMN_USE_IN] },
        )

        val exported = RoundTrip.export(db)
        val lines = exported.lines()
        assertTrue("2 _USE fan, family" in lines)
        assertTrue("1 _USE -family" in lines)
        assertEquals(emptyList(), RoundTrip.differences(db, GedcomImporter().import(exported).database))
    }

    @Test
    fun wrongNamesAndEvents() {
        val gedcom = """
            0 @I1@ INDI
            1 NAME John /Johnson/
            1 NAME John /Johnston/
            2 _WRONG Y
            1 BIRT
            2 DATE 1850
            2 _WRONG Y
            1 BIRT
            2 DATE 1851
            0 TRLR
        """.trimIndent()
        val first = GedcomImporter().import(gedcom)
        assertEquals(emptyList(), first.messages)
        val db = first.database
        assertEquals(listOf(null, 1), db.rows(Schema.NAME).map { it[COLUMN_IS_WRONG] })
        assertEquals(listOf(1, null), db.rows(Schema.EVEN).map { it[COLUMN_IS_WRONG] })
        val exported = RoundTrip.export(db)
        assertEquals(2, exported.lines().count { it == "2 _WRONG Y" })
        assertEquals(emptyList(), RoundTrip.differences(db, GedcomImporter().import(exported).database))
    }
}
