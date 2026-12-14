package org.barend.aitona.cli

import org.barend.aitona.importer.GedcomImporter
import org.barend.aitona.importer.ImportOptions
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals

/** Imports the GEDCOM 5.5.5 sample file and checks the resulting SQLite database. */
class SampleImportTest {
    private val sample = File("../data/sample/555SAMPLE.GED")

    private fun importSample(): File {
        val dir = Files.createTempDirectory("gedcom-import").toFile()
        val output = File(dir, "sample.sqlite")
        val result = GedcomImporter(ImportOptions(markTag = "sample")).import(sample.readBytes())
        assertEquals(listOf("Line 19, not supported: 0 @U1@ SUBM"), result.messages)
        SqliteWriter.write(result.database, output)
        return output
    }

    private fun query(file: File, sql: String): List<List<Any?>> =
        DriverManager.getConnection("jdbc:sqlite:${file.path}").use { c ->
            c.createStatement().use { s ->
                s.executeQuery(sql).use { rs ->
                    val n = rs.metaData.columnCount
                    buildList { while (rs.next()) add((1..n).map { rs.getObject(it) }) }
                }
            }
        }

    @Test
    fun sampleIntoSqlite() {
        val db = importSample()

        assertEquals(
            listOf(listOf<Any?>(1, "Robert Eugene Williams"), listOf(2, "Mary Ann Wilson"), listOf(3, "Joe Williams")),
            query(db, "select indi_id, searchname from gc_NAME order by indi_id"),
        )
        assertEquals(
            listOf(listOf<Any?>("M"), listOf("F"), listOf("M")),
            query(db, "select gcSEX from gc_INDI order by id"),
        )
        // Families: F1 = I1 x I2 with child I3; F2 = I1 with adopted child I3
        assertEquals(
            listOf(
                listOf<Any?>(1, 1, 1, null), listOf(1, 2, 2, null), listOf(1, 3, 3, null),
                listOf(2, 1, 1, null), listOf(2, 3, 4, "adopted"),
            ),
            query(db, "select fam_id, indi_id, roletype, gcPEDI from link_INDI_FAM order by fam_id, roletype"),
        )
        // Events of Robert, in sort order
        assertEquals(
            listOf(
                listOf<Any?>("BIRT", "18221002e", "Weston, Madison, Connecticut, United States of America"),
                listOf("RESI", "19000000e", null),
                listOf("DEAT", "19050414e", "Stamford, Fairfield, Connecticut, United States of America"),
                listOf("BURI", "Z002", "Spring Hill Cemetery, Stamford, Fairfield, Connecticut, United States of America"),
            ),
            query(
                db,
                "select e.code, e.sort_date, e.gcPLAC from gc_EVEN e join link_INDI_EVEN l on l.even_id = e.id " +
                    "where l.indi_id = 1 order by e.sort_date",
            ),
        )
        assertEquals(
            listOf(listOf<Any?>("Dec 1859", "18591200e")),
            query(db, "select gcDate, sort_date from gc_EVEN where code = 'MARR'"),
        )
        // Citation on the birth of Robert
        assertEquals(
            listOf(listOf<Any?>("Sec. 2, p. 45", "Madison County Birth, Death, and Marriage Records")),
            query(
                db,
                "select c.gcPAGE, s.gcTITL from link_EVEN_CIT l join gc_CIT c on c.id = l.cit_id " +
                    "join gc_SOUR s on s.id = c.sour_id where l.even_id = 1",
            ),
        )
        assertEquals(
            listOf(listOf<Any?>("BIRT, DEAT, MARR", "FROM Jan 1820 TO DEC 1825", "Madison, Connecticut, United States of America")),
            query(db, "select gcEVEN, gcDATE, gcPLAC from gc_EVEN_REC"),
        )
        assertEquals(
            listOf(listOf<Any?>("Family History Library", "13B-1234.01", "Salt Lake City", "84150")),
            query(
                db,
                "select r.gcNAME, rc.gcCALN, a.gcCITY, a.gcPOST from gc_REPO r join gc_RCIT rc on rc.repo_id = r.id " +
                    "join link_REPO_ADDR l on l.repo_id = r.id join gc_ADDR a on a.id = l.addr_id",
            ),
        )
        assertEquals(listOf(listOf<Any?>(17)), query(db, "select count(*) from gc_HEAD"))
        assertEquals(listOf(listOf<Any?>("sample")), query(db, "select distinct mark_tag from gc_INDI"))
    }

    /** bach.ged: a public sample with more people and events (see data/sample/README.md) */
    @Test
    fun bachIntoSqlite() {
        val dir = Files.createTempDirectory("gedcom-import").toFile()
        val output = File(dir, "bach.sqlite")
        val result = GedcomImporter(ImportOptions(markTag = "bach")).import(File("../data/sample/bach.ged").readBytes())
        assertEquals(listOf("Line 19, not supported: 0 @SUB1@ SUBM"), result.messages)
        SqliteWriter.write(result.database, output)

        assertEquals(
            listOf(listOf<Any?>(33, 14, 55, 47)),
            query(
                output,
                "select (select count(*) from gc_INDI), (select count(*) from gc_FAM), " +
                    "(select count(*) from gc_EVEN), (select count(*) from link_INDI_FAM)",
            ),
        )
        assertEquals(
            listOf(listOf<Any?>("Veit Bach"), listOf("Johannes Hans Bach")),
            query(output, "select searchname from gc_NAME order by id limit 2"),
        )
    }

    @Test
    fun aLargeImageIntoSqlite() {
        val gedcom = "0 HEAD\n0 @I1@ INDI\n1 NAME John /Johnson/\n1 OBJE @O1@\n0 @O1@ OBJE\n1 FILE photo.jpg\n1 FORM jpg\n0 TRLR"
        val photo = ByteArray(500_000) { it.toByte() }
        val result = GedcomImporter(ImportOptions(loadObject = { photo })).import(gedcom.encodeToByteArray())
        val output = File(Files.createTempDirectory("gedcom-import").toFile(), "large.sqlite")
        SqliteWriter.write(result.database, output)
        assertEquals(listOf(listOf<Any?>(500_000)), query(output, "select length(object_data) from gc_OBJE"))
    }
}
