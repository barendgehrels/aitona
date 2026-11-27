package org.barend.aitona.cli

import org.barend.aitona.importer.ExportOptions
import org.barend.aitona.importer.GedcomExporter
import org.barend.aitona.importer.GedcomImporter
import org.barend.aitona.importer.ImportOptions
import org.barend.aitona.importer.RoundTrip
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/**
 * Real files: imported into SQLite, exported from there, and imported again, must give the same
 * data. The family files are not in the repository: tested only where they are.
 */
class ExportTest {
    /** The samples, and the family files that are there (data/family, in .gitignore) */
    private val files = listOf("sample/555SAMPLE.GED", "sample/bach.ged") +
        File("../data/family").listFiles { f -> f.extension.lowercase() == "ged" }.orEmpty().map { "family/${it.name}" }.sorted()

    @Test
    fun exportFromSqliteImportsAsTheSameData() {
        val present = files.map { File("../data/$it") }.filter { it.isFile }
        assertTrue(present.size >= 2)
        for (file in present) {
            val first = GedcomImporter(ImportOptions(markTag = "first")).import(file.readBytes()).database
            val sqlite = File(Files.createTempDirectory("export").toFile(), "db.sqlite")
            SqliteWriter.write(first, sqlite)
            val rows = SqliteWriter.readForExport(sqlite)
            val exported = GedcomExporter({ rows.getValue(it) }, ExportOptions("6 DEC 2026", "test.ged")).export()
            val second = GedcomImporter(ImportOptions(markTag = "second")).import(exported).database
            assertEquals(emptyList(), RoundTrip.differences(first, second), file.name)
            assertEquals(exported, RoundTrip.export(second), file.name)
        }
    }

    /** As the Studio shares an image: an inline object linked to a second individual */
    @Test
    fun aSharedInlineObjectBecomesARecord() {
        val gedcom = listOf(
            "0 HEAD", "0 @I1@ INDI", "1 NAME John /Johnson/", "1 OBJE", "2 FILE wedding.jpg", "2 TITL Wedding",
            "0 @I2@ INDI", "1 NAME Mary /Smith/", "0 TRLR",
        ).joinToString("\n")
        val sqlite = File(Files.createTempDirectory("export").toFile(), "db.sqlite")
        SqliteWriter.write(GedcomImporter().import(gedcom).database, sqlite)
        SqliteWriter.connect(sqlite).use { c -> c.createStatement().use { it.execute("INSERT INTO link_INDI_OBJE (indi_id, obje_id) VALUES (2, 1)") } }
        val rows = SqliteWriter.readForExport(sqlite)
        val lines = GedcomExporter({ rows.getValue(it) }, ExportOptions("8 DEC 2026", "test.ged")).export().lines()
        assertEquals(2, lines.count { it == "1 OBJE @O1@" })
        assertEquals(1, lines.count { it == "1 FILE wedding.jpg" })
        assertTrue("0 @O1@ OBJE" in lines)
    }
}
