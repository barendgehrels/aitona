package org.barend.aitona.importer

import org.barend.aitona.importer.Schema as S
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class AdditionsImportTest {
    private val baseGedcom = """
        0 HEAD
        1 CHAR UTF-8
        0 @I1@ INDI
        1 NAME John /Johnson/
        1 SEX M
        1 BIRT
        2 DATE 1 JAN 1900
        0 @I2@ INDI
        1 NAME Mary /Smith/
        1 SEX F
        0 @I3@ INDI
        1 NAME Ken /Johnson/
        1 SEX M
        0 @F1@ FAM
        1 HUSB @I1@
        1 WIFE @I2@
        1 CHIL @I3@
        0 @S1@ SOUR
        1 TITL Church book
        0 TRLR
    """.trimIndent()

    /** The base as the CLI and the service read it, here from an import in memory */
    private fun baseOf(db: ImportedDatabase, mark: String): BaseDatabase {
        val records = BaseDatabase.RECORD_TABLES.map { table -> db.rows(table).map { listOf(it["id"], it["xref_id"]) } }
        val maxIds = BaseDatabase.COUNTED_TABLES.map { table -> listOf(listOf(db.rows(table).mapNotNull { it.int("id") }.maxOrNull())) }
        val links = db.rows(S.LINK_INDI_FAM).map { listOf(it["fam_id"], it["indi_id"], it["roletype"], it["seq"]) }
        val nameSeq = db.rows(S.NAME).groupBy { it.int("indi_id") }.map { (indi, names) -> listOf(indi, names.maxOf { it.int("seq")!! }) }
        val markQueries = BaseDatabase.QUERIES.size - records.size - maxIds.size - 3
        val sequences = listOf(listOf<Any?>(S.INDI.name, 50))  // individuals up to 50 were there once
        val results = records + maxIds + listOf(links, nameSeq) + List(markQueries) { listOf(listOf<Any?>(mark)) } + listOf(sequences)
        return BaseDatabase.fromResults(results)
    }

    private val base = baseOf(GedcomImporter(ImportOptions(markTag = "base")).import(baseGedcom).database, "base")

    private fun add(gedcom: String, mark: String = "additions") =
        GedcomImporter(ImportOptions(markTag = mark, base = base)).import(gedcom.trimIndent())

    @Test
    fun existingIndividualGetsNewFactsWithoutANewRow() {
        val result = add(
            """
            0 HEAD
            0 @I1@ INDI
            1 NAME Jonathan /Johnson/
            1 SEX F
            1 DEAT
            2 DATE 1970
            2 SOUR @S1@
            0 TRLR
            """,
        )
        assertEquals(emptyList(), result.errors)
        val db = result.database
        assertEquals(0, db.count(S.INDI))                     // John's row isn't changed
        assertEquals(0, db.count(S.HEAD))                     // the database keeps its header
        val name = db.rows(S.NAME).single()
        assertEquals(1, name["indi_id"])
        assertEquals(2, name["seq"])                          // after the main name, which stays first
        val event = db.rows(S.EVEN).single()
        assertTrue(event.int("id")!! > base.maxIds.getValue(S.EVEN))
        assertEquals(1, db.rows(S.LINK_INDI_EVEN).single()["indi_id"])
        assertEquals(1, db.rows(S.CIT).single()["sour_id"])   // the existing source
        assertTrue(result.messages.any { "SEX of an existing record is not changed" in it })
    }

    @Test
    fun newIndividualsAndFamiliesGetNewIdsAndXrefs() {
        val result = add(
            """
            0 @I1000@ INDI
            1 NAME Peter /Johnson/
            1 SEX M
            0 @N2@ FAM
            1 HUSB @I1000@
            1 CHIL @I1@
            1 MARR
            2 DATE 1890
            0 @F1@ FAM
            1 CHIL @N3@
            1 CHIL @I3@
            0 @N3@ INDI
            1 NAME Gertie /Johnson/
            """,
        )
        assertEquals(emptyList(), result.errors)
        val db = result.database
        // The next ids, after the highest ever handed out (50, of individuals deleted since), not the numbers in the file's XREFs (1000)
        assertEquals(listOf("@I51@", "@I52@"), db.rows(S.INDI).map { it["xref_id"] })
        assertEquals(mapOf("@I1000@" to "@I51@", "@N2@" to "@F2@", "@N3@" to "@I52@"), result.newXrefs)
        val links = db.rows(S.LINK_INDI_FAM)
        // Peter and John in the new family; Gertie a second child of the existing one, Ken not twice
        assertEquals(
            listOf(Triple(2, 51, S.ROLE_HUSB), Triple(2, 1, S.ROLE_CHILD), Triple(1, 52, S.ROLE_CHILD)),
            links.map { Triple(it.int("fam_id"), it.int("indi_id"), it.int("roletype")) },
        )
        assertEquals(2, links.last()["seq"])                 // after Ken
        assertTrue(links.all { it.int("id")!! > base.maxIds.getValue(S.LINK_INDI_FAM) })
    }

    @Test
    fun unknownXrefIsLeftOutWithAWarning() {
        val result = add(
            """
            0 @N1@ FAM
            1 CHIL @I99@
            """,
        )
        assertEquals(emptyList(), result.errors)
        assertTrue(result.messages.any { it.contains("Not in the file, so left out (1 references): @I99@") }, result.messages.toString())
        assertTrue(result.database.rows(S.LINK_INDI_FAM).isEmpty())
    }

    @Test
    fun secondHusbandOfAnExistingFamilyIsRefused() {
        val result = add(
            """
            0 @N1@ INDI
            1 NAME Other /Man/
            0 @F1@ FAM
            1 HUSB @N1@
            """,
        )
        assertTrue(result.errors.single().contains("the family has a HUSB already"))
    }

    @Test
    fun aMarkIsAddedOnce() {
        val result = add("0 @I1@ INDI\n1 NOTE again", mark = "base")
        assertTrue(result.errors.single().contains("'base' was imported before"))
    }
}
