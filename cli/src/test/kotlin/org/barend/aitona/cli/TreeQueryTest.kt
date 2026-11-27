package org.barend.aitona.cli

import kotlinx.serialization.json.Json
import org.barend.aitona.importer.GedcomImporter
import org.barend.aitona.importer.ImportOptions
import org.barend.aitona.importer.TreeQuery
import org.barend.aitona.tree.TreeChild
import org.barend.aitona.tree.TreeResponse
import org.barend.aitona.tree.sortDateYear
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The tree query on SQLite (as D1 runs it), decoded with core's TreeResponse (as the apps do). */
class TreeQueryTest {
    private fun tree(gedcom: String): TreeResponse {
        val output = File(Files.createTempDirectory("tree").toFile(), "tree.sqlite")
        SqliteWriter.write(GedcomImporter(ImportOptions()).import(File(gedcom).readBytes()).database, output)
        val json = DriverManager.getConnection("jdbc:sqlite:${output.path}").use { c ->
            c.createStatement().use { s -> s.executeQuery(TreeQuery.SQL).use { rs -> rs.next(); rs.getString("tree") } }
        }
        return Json.decodeFromString<TreeResponse>(json)
    }

    @Test
    fun sampleTree() {
        val tree = tree("../data/sample/555SAMPLE.GED")
        assertEquals(listOf(1, 2, 3), tree.individuals.map { it.id })

        val robert = tree.individuals[0]
        assertEquals("Robert Eugene Williams", robert.name)
        assertEquals("Williams", robert.surname)
        assertEquals("M", robert.sex)
        assertEquals("2 Oct 1822", robert.birth?.date)
        assertEquals(1822, sortDateYear(robert.birth?.sortDate))
        assertEquals("Weston, Madison, Connecticut, United States of America", robert.birth?.place)
        assertEquals(1905, sortDateYear(robert.death?.sortDate))

        // Joe: no death
        assertNull(tree.individuals[2].death)

        val (f1, f2) = tree.families
        assertEquals(1, f1.husband)
        assertEquals(2, f1.wife)
        assertEquals(listOf(TreeChild(3)), f1.children)
        // F2: Robert with Joe adopted, and no wife
        assertNull(f2.wife)
        assertEquals(listOf(TreeChild(3, adopted = true)), f2.children)
    }

    @Test
    fun bachTree() {
        val tree = tree("../data/sample/bach.ged")
        assertEquals(33, tree.individuals.size)
        assertEquals(14, tree.families.size)
        assertEquals("Veit Bach", tree.individuals.first().name)
        // Every child and partner refers to an individual of the tree
        val ids = tree.individuals.map { it.id }.toSet()
        val referred = tree.families.flatMap { f -> listOfNotNull(f.husband, f.wife) + f.children.map { it.id } }
        assertTrue(referred.isNotEmpty() && referred.all { it in ids })
    }
}
