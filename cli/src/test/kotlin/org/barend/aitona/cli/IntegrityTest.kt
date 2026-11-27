package org.barend.aitona.cli

import org.barend.aitona.importer.GedcomImporter
import org.barend.aitona.importer.ImportOptions
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import java.sql.SQLException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class IntegrityTest {
    private fun sample(): File {
        val imported = GedcomImporter(ImportOptions(markTag = "t")).import(File("../data/sample/555SAMPLE.GED").readBytes()).database
        val sqlite = File(Files.createTempDirectory("integrity").toFile(), "db.sqlite")
        SqliteWriter.write(imported, sqlite)
        return sqlite
    }

    private fun count(sqlite: File, sql: String): Int = SqliteWriter.connect(sqlite).use { c ->
        c.createStatement().use { s -> s.executeQuery("SELECT count(*) FROM $sql").use { it.next(); it.getInt(1) } }
    }

    private fun execute(sqlite: File, sql: String, foreignKeys: Boolean = true) {
        val connection = if (foreignKeys) SqliteWriter.connect(sqlite) else DriverManager.getConnection("jdbc:sqlite:${sqlite.path}")
        connection.use { c -> c.createStatement().use { it.execute(sql) } }
    }

    @Test
    fun aDeleteByHandLeavesNothingBroken() {
        val sqlite = sample()
        assertEquals(emptyList(), SqliteWriter.check(sqlite))
        val events = count(sqlite, "gc_EVEN")
        val ownEvents = count(sqlite, "link_INDI_EVEN WHERE indi_id = 1")

        // As in the D1 explorer: the names, links and events of the individual go with them
        execute(sqlite, "DELETE FROM gc_INDI WHERE id = 1")
        assertEquals(0, count(sqlite, "gc_NAME WHERE indi_id = 1"))
        assertEquals(0, count(sqlite, "link_INDI_FAM WHERE indi_id = 1"))
        assertEquals(events - ownEvents, count(sqlite, "gc_EVEN"))
        // Only unused notes and objects may be left over
        val problems = SqliteWriter.check(sqlite).map { it.first }
        assertEquals(emptyList(), problems.filter { it != "gc_NOTE rows that nothing refers to" && it != "gc_OBJE rows that nothing refers to" })
    }

    @Test
    fun aCitedSourceStays() {
        val sqlite = sample()
        assertFailsWith<SQLException> { execute(sqlite, "DELETE FROM gc_SOUR WHERE id IN (SELECT sour_id FROM gc_CIT)") }
        // Without the foreign keys enforced (sqlite3 without PRAGMA foreign_keys = ON) --check finds what goes wrong
        execute(sqlite, "DELETE FROM gc_SOUR WHERE id IN (SELECT sour_id FROM gc_CIT)", foreignKeys = false)
        assertTrue("gc_CIT.sour_id refers to a missing row of gc_SOUR" in SqliteWriter.check(sqlite).map { it.first })
    }
}
