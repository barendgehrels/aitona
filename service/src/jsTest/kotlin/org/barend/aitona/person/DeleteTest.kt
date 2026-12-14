package org.barend.aitona.person

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.await
import kotlinx.coroutines.promise
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.serviceJson
import org.barend.aitona.importer.GedcomImporter
import org.barend.aitona.importer.Integrity
import org.barend.aitona.importer.PersonQuery
import org.barend.aitona.importer.SqlExport
import org.barend.aitona.testing.fakeD1
import org.barend.aitona.testing.historyRows
import org.barend.aitona.tree.TreeChild
import org.barend.aitona.tree.TreeFamily
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

@OptIn(DelicateCoroutinesApi::class)
class DeleteTest {
    private val changed = "2026-12-08 10:00:00"

    /**
     * John (1) and Mary (2) with son Peter (3), family 1. Peter has a birth with a source and a note,
     * a name with a note, an own note, the note record N1 and photo record O1 (both shared with
     * Mary), and an association with John. Ken (4) has a childless marriage with Kate (5),
     * family 2, and a marriage with Amy (6) that has a marriage date, family 3. Gary (7) has a
     * son Nick (8), family 4, without a mother.
     */
    private val gedcom = """
        0 HEAD
        0 @I1@ INDI
        1 NAME John /Johnson/
        1 SEX M
        1 FAMS @F1@
        0 @I2@ INDI
        1 NAME Mary /Smith/
        1 SEX F
        1 FAMS @F1@
        1 NOTE @N1@
        1 OBJE @O1@
        0 @I3@ INDI
        1 NAME Peter /Johnson/
        2 NOTE Called Pietje
        1 SEX M
        1 BIRT
        2 DATE 1850
        2 SOUR @S1@
        3 PAGE 12
        2 NOTE At home
        1 NOTE Organist
        1 NOTE @N1@
        1 OBJE @O1@
        1 OBJE
        2 FILE piet.jpg
        1 ASSO @I1@
        2 RELA Godfather
        1 FAMC @F1@
        0 @I4@ INDI
        1 NAME Ken /Fisher/
        1 FAMS @F2@
        1 FAMS @F3@
        0 @I5@ INDI
        1 NAME Kate /Wood/
        1 FAMS @F2@
        0 @I6@ INDI
        1 NAME Amy /Cook/
        1 FAMS @F3@
        0 @I7@ INDI
        1 NAME Gary /Miller/
        1 FAMS @F4@
        0 @I8@ INDI
        1 NAME Nick /Miller/
        1 FAMC @F4@
        0 @F1@ FAM
        1 HUSB @I1@
        1 WIFE @I2@
        1 CHIL @I3@
        0 @F2@ FAM
        1 HUSB @I4@
        1 WIFE @I5@
        0 @F3@ FAM
        1 HUSB @I4@
        1 WIFE @I6@
        1 MARR
        2 DATE 1880
        0 @F4@ FAM
        1 HUSB @I7@
        1 CHIL @I8@
        0 @N1@ NOTE Both emigrated
        0 @O1@ OBJE
        1 FILE family.jpg
        0 @S1@ SOUR
        1 TITL Church book
        0 TRLR
    """.trimIndent()

    private fun database(): D1Database {
        val db = fakeD1()
        val imported = GedcomImporter().import(gedcom).database
        (SqlExport.createStatements() + SqlExport.inserts(imported)).forEach { db.asDynamic().exec(it) }
        return db
    }

    private suspend fun count(db: D1Database, sql: String): Int {
        val row: dynamic = db.prepare("SELECT count(*) AS n FROM $sql").first<Any>().await()
        return row.n as Int
    }

    private suspend fun person(db: D1Database, id: Int): PersonResponse {
        val row: dynamic = db.prepare(PersonQuery.SQL).bind(id).first<Any>().await() ?: fail("no row")
        return serviceJson.decodeFromString<PersonResponse>(row.person as String)
    }

    /** Nothing left behind: no links to missing rows, no rows that nothing refers to */
    private suspend fun assertConsistent(db: D1Database) {
        val problems = Integrity.checks.mapNotNull { check ->
            val row: dynamic = db.prepare(check.sql).first<Any>().await()
            if ((row.n as Int) == 0) null else "${check.description}: ${row.ids}"
        }
        assertEquals(emptyList(), problems)
    }

    private suspend fun delete(db: D1Database, id: Int, preview: Boolean = false) =
        deleteIndividual(db, DeleteIndividualRequest(id, preview), changed)

    @Test
    fun aChildWithAllThatIsTheirs() = GlobalScope.promise {
        val db = database()
        assertConsistent(db)

        val preview = delete(db, 3, preview = true)
        assertFalse(preview.deleted)
        assertEquals(1, preview.names)
        assertEquals(1, preview.events)
        assertEquals(2, preview.notes)
        assertEquals(2, preview.media)
        assertEquals(1, preview.citations)
        assertEquals(emptyList(), preview.removedFamilies)
        assertEquals(listOf(TreeFamily(1, husband = 1, wife = 2)), preview.keptFamilies)
        assertEquals(8, count(db, "gc_INDI"))  // a preview changes nothing

        assertTrue(delete(db, 3).deleted)
        assertEquals(0, count(db, "gc_INDI WHERE id = 3"))
        assertEquals(0, count(db, "gc_EVEN WHERE code = 'BIRT'"))
        assertEquals(0, count(db, "gc_CIT"))
        assertEquals(0, count(db, "gc_ASSO"))
        // The shared note and photo stay, for Mary; Peter's own ones go
        assertEquals(listOf("Both emigrated"), person(db, 2).notes.map { it.text })
        assertEquals(1, person(db, 2).media.size)
        assertEquals(1, count(db, "gc_NOTE"))
        assertEquals(1, count(db, "gc_OBJE"))
        assertEquals(1, count(db, "gc_FAM WHERE id = 1 AND gcCHAN = '$changed'"))
        assertConsistent(db)
    }

    @Test
    fun theHistoryHasTheDeletedRecords() = GlobalScope.promise {
        val db = database()
        deleteIndividual(db, DeleteIndividualRequest(5, preview = true), changed, userId = 2)
        deleteIndividual(db, DeleteIndividualRequest(5, preview = false), changed, userId = 2)
        deleteIndividual(db, DeleteIndividualRequest(6, preview = false), changed, userId = 2)
        assertEquals(
            listOf("2 delete gc_INDI 5 null", "2 delete gc_FAM 2 null", "2 delete gc_INDI 6 null", "2 update gc_FAM 3 members"),
            historyRows(db),
        )
    }

    @Test
    fun theFamilyRule() = GlobalScope.promise {
        val db = database()
        // Kate: Ken is left alone in a family without anything of its own: it goes
        val trijn = delete(db, 5)
        assertEquals(listOf(2), trijn.removedFamilies)
        assertEquals(0, count(db, "gc_FAM WHERE id = 2"))
        assertEquals(1, count(db, "gc_INDI WHERE id = 4 AND gcCHAN = '$changed'"))

        // Amy: the family has a marriage date: it stays, with Ken
        val aaf = delete(db, 6)
        assertEquals(emptyList(), aaf.removedFamilies)
        assertEquals(listOf(TreeFamily(3, husband = 4)), aaf.keptFamilies)
        assertEquals(1, count(db, "link_FAM_EVEN WHERE fam_id = 3"))

        // Gary: only his son is left: the family goes, the son stays
        assertEquals(listOf(4), delete(db, 7).removedFamilies)
        assertEquals(1, count(db, "gc_INDI WHERE id = 8"))

        // John: Mary and Peter are left
        assertEquals(listOf(TreeFamily(1, wife = 2, children = listOf(TreeChild(3)))), delete(db, 1).keptFamilies)
        // Ken: nobody is left in family 3: it goes, with its marriage
        assertEquals(listOf(3), delete(db, 4).removedFamilies)
        assertEquals(0, count(db, "gc_EVEN WHERE code = 'MARR'"))
        assertConsistent(db)

        val status = (runCatching { delete(db, 99) }.exceptionOrNull() as? ServiceException)?.status
        assertEquals(404, status)
    }
}
