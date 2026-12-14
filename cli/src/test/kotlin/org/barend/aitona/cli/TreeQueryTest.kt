package org.barend.aitona.cli

import kotlinx.serialization.json.Json
import org.barend.aitona.importer.GedcomImporter
import org.barend.aitona.importer.ImportOptions
import org.barend.aitona.importer.TreeQuery
import org.barend.aitona.person.Crop
import org.barend.aitona.tree.TreeChild
import org.barend.aitona.tree.TreeName
import org.barend.aitona.tree.TreePortrait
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
    private fun tree(gedcom: String, vararg extra: String): TreeResponse {
        val output = File(Files.createTempDirectory("tree").toFile(), "tree.sqlite")
        SqliteWriter.write(GedcomImporter(ImportOptions()).import(File(gedcom).readBytes()).database, output)
        val json = DriverManager.getConnection("jdbc:sqlite:${output.path}").use { c ->
            c.createStatement().use { s -> extra.forEach { s.execute(it) } }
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
        assertEquals("Dec 1859", f1.married?.date)
        assertNull(tree.families[1].married)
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

    @Test
    fun portraits() {
        val gedcom = File(Files.createTempDirectory("portraits").toFile(), "portraits.ged")
        gedcom.writeText(
            """
            0 @I1@ INDI
            1 NAME John /Johnson/
            1 OBJE @O1@
            2 _PRIM Y
            2 _CROP
            3 LEFT 50
            3 TOP 10
            3 WIDTH 30
            3 HEIGHT 40
            0 @I2@ INDI
            1 NAME Mary /Smith/
            1 OBJE @O1@
            0 @I3@ INDI
            1 NAME Peter /Johnson/
            1 OBJE @O2@
            2 _PRIM Y
            0 @O1@ OBJE
            1 FILE photos/wedding.jpg
            0 @O2@ OBJE
            1 FILE photos/peter.pdf
            0 TRLR
            """.trimIndent(),
        )
        val sha = "a".repeat(64)
        val tree = tree(
            gedcom.path,
            "INSERT INTO ai_media (file, r2_key, display_key, sha256) VALUES ('photos/wedding.jpg', 'o', 'd', '$sha')",
            "INSERT INTO ai_media (file, r2_key, sha256) VALUES ('photos/peter.pdf', 'o', '${"b".repeat(64)}')",
        )
        // John's crop; Mary has no portrait; Peter's has no display copy
        assertEquals(TreePortrait(sha, Crop(0.5, 0.1, 0.3, 0.4)), tree.individuals[0].portrait)
        assertNull(tree.individuals[1].portrait)
        assertNull(tree.individuals[2].portrait)
    }

    @Test
    fun namesForChartsAndLeftOut() {
        val gedcom = File(Files.createTempDirectory("use").toFile(), "use.ged")
        gedcom.writeText(
            """
            0 @I1@ INDI
            1 NAME Johann Sebastian /Bach/
            1 NAME J.S. /Bach/
            2 _USE fan
            0 @I2@ INDI
            1 NAME Mary /Smith/
            1 _USE -family
            0 TRLR
            """.trimIndent(),
        )
        val tree = tree(gedcom.path)
        assertEquals(listOf(TreeName("J.S. Bach", "Bach", "fan")), tree.individuals[0].names)
        assertNull(tree.individuals[0].useIn)
        assertEquals(emptyList(), tree.individuals[1].names)
        assertEquals("-family", tree.individuals[1].useIn)
    }
}
