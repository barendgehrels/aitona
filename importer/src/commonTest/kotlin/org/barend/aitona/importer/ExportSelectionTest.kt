package org.barend.aitona.importer

import org.barend.aitona.gedcom.ExportRequest
import org.barend.aitona.gedcom.ExportScope
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

/**
 * A made-up family, with the selected person Peter (I5):
 * - Gordon and Gina (I1, I2) are the parents of Frank (I3), who with Mary (I4) has Peter and Paul (I6);
 * - Peter has a son Kim (I8) with Sue (I7), whose parents are Sam and Sally (I9, I10);
 * - Sam has a second family with Other (I11) and the child Olaf (I12), a half sibling of Sue;
 * - Peter has a second spouse, Zoe (I13), whose parents are Hal and Ida (I14, I15).
 */
class ExportSelectionTest {
    private val db = GedcomImporter().import(gedcom).database
    private val rowsOf: (Table) -> List<Row> = { db.rows(it) }

    private fun export(request: ExportRequest): String =
        GedcomExporter(exportedRows(request, rowsOf), ExportOptions(referencedOnly = request.scope != ExportScope.EVERYONE)).export()

    private fun individuals(text: String): Set<String> =
        Regex("""0 @(I\d+)@ INDI""").findAll(text).map { it.groupValues[1] }.toSet()

    private fun families(text: String): Set<String> =
        Regex("""0 @(F\d+)@ FAM""").findAll(text).map { it.groupValues[1] }.toSet()

    private fun descendants() = export(ExportRequest(ExportScope.DESCENDANTS, 5))

    private fun ascendants() = export(ExportRequest(ExportScope.ASCENDANTS, 5))

    @Test
    fun everyoneIsTheWholeDatabase() {
        val text = export(ExportRequest())
        assertEquals((1..15).map { "I$it" }.toSet(), individuals(text))
        assertEquals((1..7).map { "F$it" }.toSet(), families(text))
    }

    @Test
    fun ascendantsAreThePedigreeWithSiblings() {
        val text = ascendants()
        // Peter, his parents and their parents, and his sibling Paul; not his spouses, children or their families
        assertEquals(setOf("I1", "I2", "I3", "I4", "I5", "I6"), individuals(text))
        assertEquals(setOf("F1", "F2"), families(text))
    }

    @Test
    fun descendantsWithSpousesAndTheAncestorsOfTheSpouses() {
        val text = descendants()
        // Peter, his descendants, his spouses, and the ancestors (with siblings) of those spouses
        assertEquals(setOf("I5", "I7", "I8", "I9", "I10", "I13", "I14", "I15"), individuals(text))
        // Peter's families with Sue and Zoe, the parent families of both spouses
        assertEquals(setOf("F3", "F4", "F6", "F7"), families(text))
    }

    @Test
    fun aSourceOnlyOfPeopleOutsideTheBranchIsLeftOut() {
        assertTrue("0 @S2@ SOUR" in export(ExportRequest()))
        assertFalse("0 @S2@ SOUR" in ascendants())
        assertTrue("0 @S1@ SOUR" in ascendants())
    }

    @Test
    fun theSwitches() {
        val everyone = export(ExportRequest())
        assertTrue("1 NOTE @N1@" in everyone)
        assertTrue("0 @N1@ NOTE" in everyone)
        assertTrue("0 @S1@ SOUR" in everyone)

        val withoutNotes = export(ExportRequest(notes = false))
        assertFalse("NOTE" in withoutNotes)
        assertTrue("0 @S1@ SOUR" in withoutNotes)

        val withoutSources = export(ExportRequest(sources = false))
        // The header has a SOUR of its own, the pointers to sources have "SOUR @"
        assertFalse("SOUR @" in withoutSources)
        assertFalse("0 @S1@ SOUR" in withoutSources)
        assertTrue("1 NOTE @N1@" in withoutSources)
    }

    @Test
    fun aBranchNeedsItsPerson() {
        assertFailsWith<IllegalArgumentException> { exportedRows(ExportRequest(ExportScope.ASCENDANTS), rowsOf) }
    }

    private companion object {
        val gedcom = """
            0 HEAD
            1 CHAR UTF-8
            0 @I1@ INDI
            1 NAME Gordon /Gardner/
            1 NOTE @N1@
            1 SOUR @S1@
            2 PAGE p. 3
            0 @I2@ INDI
            1 NAME Gina /Gardner/
            0 @I3@ INDI
            1 NAME Frank /Gardner/
            0 @I4@ INDI
            1 NAME Mary /Gardner/
            0 @I5@ INDI
            1 NAME Peter /Gardner/
            1 SOUR @S1@
            2 PAGE p. 5
            0 @I6@ INDI
            1 NAME Paul /Gardner/
            0 @I7@ INDI
            1 NAME Sue /Smith/
            0 @I8@ INDI
            1 NAME Kim /Gardner/
            0 @I9@ INDI
            1 NAME Sam /Smith/
            0 @I10@ INDI
            1 NAME Sally /Smith/
            0 @I11@ INDI
            1 NAME Other /Smith/
            0 @I12@ INDI
            1 NAME Olaf /Smith/
            1 SOUR @S2@
            0 @I13@ INDI
            1 NAME Zoe /Brown/
            0 @I14@ INDI
            1 NAME Hal /Brown/
            0 @I15@ INDI
            1 NAME Ida /Brown/
            0 @S1@ SOUR
            1 TITL Family bible
            0 @S2@ SOUR
            1 TITL Other archive
            0 @N1@ NOTE A note on the grandfather
            0 @F1@ FAM
            1 HUSB @I1@
            1 WIFE @I2@
            1 CHIL @I3@
            0 @F2@ FAM
            1 HUSB @I3@
            1 WIFE @I4@
            1 CHIL @I5@
            1 CHIL @I6@
            0 @F3@ FAM
            1 HUSB @I5@
            1 WIFE @I7@
            1 CHIL @I8@
            0 @F4@ FAM
            1 HUSB @I9@
            1 WIFE @I10@
            1 CHIL @I7@
            0 @F5@ FAM
            1 HUSB @I9@
            1 WIFE @I11@
            1 CHIL @I12@
            0 @F6@ FAM
            1 HUSB @I5@
            1 WIFE @I13@
            0 @F7@ FAM
            1 HUSB @I14@
            1 WIFE @I15@
            1 CHIL @I13@
            0 TRLR
        """.trimIndent()
    }
}
