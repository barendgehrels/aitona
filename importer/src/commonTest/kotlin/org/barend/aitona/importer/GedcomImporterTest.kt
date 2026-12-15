package org.barend.aitona.importer

import org.barend.aitona.importer.Schema as S
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class GedcomImporterTest {
    private val gedcom = """
        0 HEAD
        1 CHAR UTF-8
        0 @I1@ INDI
        1 NAME John /Johnson/
        2 NPFX Dr.
        2 NOTE Name note
        1 SEX M
        1 BIRT
        2 DATE 1 JAN 1900
        2 PLAC Amsterdam
        3 MAP
        4 LATI N52.37
        4 LONG E4.89
        3 NOTE About the place
        1 OCCU Baker
        2 AGE 30y
        1 FAMS @F1@
        2 NOTE Note on spouse link
        1 ADDR Main street 1
        2 CITY Utrecht
        1 PHON 012-345
        1 ASSO @I2@
        2 RELA Godfather
        1 ALIA @I3@
        1 REFN 123
        2 TYPE user
        1 OBJE
        2 FILE photo.jpg
        3 FORM jpg
        2 TITL Portrait
        1 CHAN
        2 DATE 5 MAR 2020
        3 TIME 13:45:10
        1 _CUSTOM ignored silently
        1 UNKNOWN reported
        0 @I2@ INDI
        1 NAME Peter /Johnson/
        1 FAMC @F1@
        2 PEDI adopted
        2 NOTE Note on child link
        1 SOUR @S1@
        2 PAGE 12
        2 DATA
        3 DATE 1950
        3 TEXT First
        3 TEXT Second
        2 QUAY 3
        1 SOUR An inline source
        0 @F1@ FAM
        1 HUSB @I1@
        1 CHIL @I2@
        1 MARR
        2 DATE ABT 1925
        2 HUSB
        3 AGE 25y
        0 @N1@ NOTE (Research):Shared note
        1 CONT second line
        0 @S1@ SOUR
        1 TITL Register
        1 REPO @R1@
        2 CALN A-1
        3 MEDI Book
        2 CALN B-2
        2 NOTE On B-2
        1 NOTE @N1@
        0 @R1@ REPO
        1 NAME Archive
        0 TRLR
    """.trimIndent()

    private val result = GedcomImporter(ImportOptions(markTag = "test")).import(gedcom)
    private val db = result.database

    @Test
    fun individualsAndNames() {
        assertEquals(listOf(1, 2), db.rows(S.INDI).map { it.int("id") })
        assertEquals("M", db.rows(S.INDI)[0]["gcSEX"])
        val name = db.rows(S.NAME)[0]
        assertEquals("John", name["gcGIVN"])
        assertEquals("Johnson", name["gcSURN"])
        assertEquals("Dr.", name["gcNPFX"])
        assertEquals("John Johnson", name["searchname"])
        assertEquals("test", name[COLUMN_MARK_TAG])
        assertEquals(name.int("id"), db.rows(S.LINK_NAME_NOTE)[0].int("name_id"))
        assertEquals("2020-03-05 13:45:10", db.rows(S.INDI)[0][COLUMN_CHAN])
    }

    @Test
    fun eventsAndPlaces() {
        val birth = db.rows(S.EVEN).first { it["code"] == "BIRT" }
        assertEquals("19000101e", birth["sort_date"])
        assertEquals("Amsterdam", birth["gcPLAC"])
        assertEquals(52.37, birth["gcLATI"])
        assertEquals(4.89, birth["gcLONG"])
        val placeNote = db.rows(S.LINK_EVEN_NOTE).single()
        assertEquals("PLAC", placeNote["code"])
        assertEquals(birth.int("id"), placeNote.int("even_id"))

        // Sorted on birth date + age
        val occupation = db.rows(S.EVEN).first { it["code"] == "OCCU" }
        assertEquals("Baker", occupation["attribute"])
        assertEquals("19300101e", occupation["sort_date"])

        val marriage = db.rows(S.EVEN).first { it["code"] == "MARR" }
        assertEquals("19250000f", marriage["sort_date"])
        assertEquals("25y", marriage["HUSB_AGE"])
        assertEquals(1, db.rows(S.LINK_FAM_EVEN).single().int("fam_id"))
    }

    @Test
    fun aMarriageTypeIsKept() {
        // The TYPE of a MARR (free text in GEDCOM, such as a registered partnership) is stored as it is
        val partnership = """
            0 HEAD
            0 @I1@ INDI
            1 NAME Jan /Jansen/
            0 @I2@ INDI
            1 NAME Piet /Pietersen/
            0 @F1@ FAM
            1 HUSB @I1@
            1 WIFE @I2@
            1 MARR
            2 TYPE registered partnership
            2 DATE 12 MAR 2001
            2 PLAC Amsterdam, Netherlands
            0 TRLR
        """.trimIndent()
        val marriage = GedcomImporter(ImportOptions(markTag = "test")).import(partnership).database.rows(S.EVEN).single()
        assertEquals("MARR", marriage["code"])
        assertEquals("registered partnership", marriage["gcTYPE"])
    }

    @Test
    fun familyLinks() {
        val links = db.rows(S.LINK_INDI_FAM)
        assertEquals(2, links.size)
        val child = links.first { it.int("indi_id") == 2 }
        assertEquals("adopted", child["gcPEDI"])
        assertEquals(S.ROLE_ADOPTED_CHILD, child["roletype"])

        // Notes on FAMS / FAMC refer to the link record
        val linkNotes = db.rows(S.LINK_INDIFAM_NOTE)
        assertEquals(2, linkNotes.size)
        assertEquals(setOf(links[0].int("id"), child.int("id")), linkNotes.map { it.int("indifam_id") }.toSet())
    }

    @Test
    fun addressAndOther() {
        // ADDR on an individual becomes a RESI event with an address
        val resi = db.rows(S.EVEN).first { it["code"] == "RESI" }
        val addrLink = db.rows(S.LINK_EVEN_ADDR).single()
        assertEquals(resi.int("id"), addrLink.int("even_id"))
        val addr = db.rows(S.ADDR).single()
        assertEquals("Main street 1", addr["gcAddr"])
        assertEquals("Utrecht", addr["gcCITY"])
        assertEquals("012-345", db.rows(S.OTHER).single()["contents"])
        assertEquals(1, db.rows(S.LINK_INDI_OTHER).single().int("indi_id"))
    }

    @Test
    fun associationsReferencesObjects() {
        val asso = db.rows(S.ASSO)
        // The alias @I3@ is not in the file: left out, as the foreign keys would refuse it
        assertEquals(listOf("Godfather"), asso.map { it["gcRela"] })
        assertTrue(result.messages.any { it.startsWith("Not in the file, so left out (1 references): @I3@") }, result.messages.toString())
        assertEquals(2, asso[0].int("indi_id_2"))
        val refn = db.rows(S.REFN).single()
        assertEquals("123", refn["gcRefn"])
        assertEquals("user", refn["gcType"])
        val obje = db.rows(S.OBJE).single()
        assertEquals("photo.jpg", obje["gcFILE"])
        assertEquals("jpg", obje["gcFORM"])
        assertEquals("Portrait", obje["gcTITL"])
        assertNull(obje["object_data"]) // no loader given
    }

    @Test
    fun citationsAndSources() {
        val citations = db.rows(S.CIT)
        assertEquals(2, citations.size)
        assertEquals("12", citations[0]["gcPAGE"])
        assertEquals("First\nSecond", citations[0]["gcTEXT"])
        assertEquals("1950", citations[0]["gcDate"])
        assertEquals("3", citations[0]["gcQUAY"])

        val sources = db.rows(S.SOUR)
        // Inline source got its own record, with the text as title
        assertEquals(setOf("An inline source", "Register"), sources.map { it["gcTITL"] }.toSet())
        assertEquals(sources.first { it["gcTITL"] == "Register" }.int("id"), citations[0].int("sour_id"))

        // Every CALN its own repository citation
        val rcit = db.rows(S.RCIT)
        assertEquals(listOf("A-1", "B-2"), rcit.map { it["gcCALN"] })
        assertEquals("Book", rcit[0]["gcMEDI"])
        assertEquals(rcit[1].int("id"), db.rows(S.LINK_RCIT_NOTE).single().int("rcit_id"))
        assertEquals("Archive", db.rows(S.REPO).single()["gcNAME"])
    }

    @Test
    fun notes() {
        val shared = db.rows(S.NOTE).first { it["xref_id"] == "@N1@" }
        assertEquals("Shared note\nsecond line", shared["gcNote"])
        assertEquals("Research", shared["notetype"])
        // The reference from the source uses the same id
        assertEquals(shared.int("id"), db.rows(S.LINK_SOUR_NOTE).single().int("note_id"))
    }

    @Test
    fun unsupported() {
        val unsupported = db.rows(S.NOT_SUPPORTED)
        assertEquals(listOf("UNKNOWN"), unsupported.map { it["code"] })
        assertTrue(result.messages.any { it.contains("not supported: 1 UNKNOWN") }, result.messages.toString())
    }

    @Test
    fun sqlForEveryTable() {
        assertTrue(SqlExport.createStatements().size >= S.tables.size)
        val inserts = SqlExport.inserts(db)
        // One multi-row statement per non-empty table
        val indi = inserts.single { it.startsWith("INSERT INTO gc_INDI ") }
        assertTrue(indi.contains("(1, '@I1@', 'M', 'test', '2020-03-05 13:45:10')"), indi)
        // Columns without any value are left out
        assertTrue(!indi.contains("gcRFN"), indi)
    }

    @Test
    fun rowsWrittenCountsIndexEntries() {
        // gc_INDI has no index; link_INDI_FAM has two (indi_id, fam_id)
        val records = S.tables.sumOf { db.count(it) }
        val indexEntries = S.tables.sumOf { db.count(it) * it.indexed.size }
        assertEquals(records + indexEntries, SqlExport.rowsWritten(db))
        assertEquals(S.tables.size, SqlExport.deleteStatements().size)
    }

    @Test
    fun largeTablesAreSplitIntoStatements() {
        val many = (1..2000).joinToString("\n") { "0 @I$it@ INDI\n1 NAME Person /Number $it/" }
        val big = GedcomImporter().import("0 HEAD\n$many\n0 TRLR").database
        val names = SqlExport.inserts(big, maxStatementBytes = 10_000).filter { it.startsWith("INSERT INTO gc_NAME ") }
        assertTrue(names.size > 1)
        assertTrue(names.all { it.encodeToByteArray().size <= 10_000 })
        assertEquals(2000, names.sumOf { s -> s.split("), (").size })
    }

    @Test
    fun aLargeRecordOnlyWhereAllowed() {
        val gedcom = "0 HEAD\n0 @I1@ INDI\n1 NAME John /Johnson/\n1 OBJE @O1@\n0 @O1@ OBJE\n1 FILE photo.jpg\n1 FORM jpg\n0 TRLR"
        val photo = ByteArray(60_000) { it.toByte() }
        val db = GedcomImporter(ImportOptions(loadObject = { photo })).import(gedcom).database
        assertFailsWith<IllegalArgumentException> { SqlExport.inserts(db) }
        val large = mutableListOf<SqlExport.LargeValue>()
        val objects = SqlExport.inserts(db, largeValues = large).filter { it.startsWith("INSERT INTO gc_OBJE ") }
        assertTrue(objects.single().length < 1000)
        assertEquals(listOf(S.OBJE.name to "object_data"), large.map { it.table.name to it.column })
        assertEquals(photo.toList(), large.single().value.toList())
    }
}
