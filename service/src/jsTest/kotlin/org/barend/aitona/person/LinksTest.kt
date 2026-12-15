package org.barend.aitona.person

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.await
import kotlinx.coroutines.promise
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.importer.GedcomImporter
import org.barend.aitona.importer.SqlExport
import org.barend.aitona.testing.fakeD1
import org.barend.aitona.tree.TreeChild
import org.barend.aitona.tree.TreeFamily
import kotlin.test.Test
import kotlin.test.assertEquals

@OptIn(DelicateCoroutinesApi::class)
class LinksTest {
    private val changed = "2026-12-15 10:00:00"

    /**
     * John (1) and Mary (2) with Peter (3, born 1830), Bob (8, no birth) and Ann (9, born 1825) in
     * family 1; Peter with his son Tom (6) in family 2; Ken (4, sex unknown), Anna (5) and Lucy (7)
     * on their own.
     */
    private val gedcom = """
        0 HEAD
        0 @I1@ INDI
        1 NAME John /Johnson/
        1 SEX M
        0 @I2@ INDI
        1 NAME Mary /Smith/
        1 SEX F
        0 @I3@ INDI
        1 NAME Peter /Johnson/
        1 SEX M
        1 BIRT
        2 DATE 1830
        0 @I4@ INDI
        1 NAME Ken /Fisher/
        0 @I5@ INDI
        1 NAME Anna /Brown/
        1 SEX F
        0 @I6@ INDI
        1 NAME Tom /Johnson/
        1 SEX M
        0 @I7@ INDI
        1 NAME Lucy /Green/
        1 SEX F
        0 @I8@ INDI
        1 NAME Bob /Johnson/
        1 SEX M
        0 @I9@ INDI
        1 NAME Ann /Johnson/
        1 SEX F
        1 BIRT
        2 DATE 1825
        0 @F1@ FAM
        1 HUSB @I1@
        1 WIFE @I2@
        1 CHIL @I3@
        1 CHIL @I8@
        1 CHIL @I9@
        0 @F2@ FAM
        1 HUSB @I3@
        1 CHIL @I6@
        0 TRLR
    """.trimIndent()

    private fun database(): D1Database {
        val db = fakeD1()
        val imported = GedcomImporter().import(gedcom).database
        (SqlExport.createStatements() + SqlExport.inserts(imported)).forEach { db.asDynamic().exec(it) }
        return db
    }

    private suspend fun link(db: D1Database, individual: Int, kind: RelativeKind, other: Int, family: Int? = null): TreeFamily {
        val id = linkRelative(db, LinkRelativeRequest(individual, kind, other, family), changed)
        return treeFamily(db, id)
    }

    private suspend fun count(db: D1Database, sql: String): Int {
        val row: dynamic = db.prepare("SELECT count(*) AS n FROM $sql").first<Any>().await()
        return row.n as Int
    }

    private suspend fun status(block: suspend () -> Unit): Int? =
        (runCatching { block() }.exceptionOrNull() as? ServiceException)?.status

    @Test
    fun noOneBecomesTheirOwnAncestor() = GlobalScope.promise {
        val db = database()
        assertEquals(400, status { link(db, 1, RelativeKind.CHILD, 1) })
        // Tom, John's grandson, as John's father
        assertEquals(409, status { link(db, 1, RelativeKind.FATHER, 6) })
        // John as a child of Peter, his son
        assertEquals(409, status { link(db, 3, RelativeKind.CHILD, 1, family = 2) })
        // Peter as father of Ken, and then Ken as father of John: Ken would be his own grandfather's father
        link(db, 4, RelativeKind.FATHER, 3)
        assertEquals(409, status { link(db, 1, RelativeKind.FATHER, 4) })
    }

    @Test
    fun fatherAndMother() = GlobalScope.promise {
        val db = database()
        // Anna has no parents: Ken (sex unknown) as father, in a new family
        assertEquals(TreeFamily(3, husband = 4, children = listOf(TreeChild(5))), link(db, 5, RelativeKind.FATHER, 4))
        assertEquals(1, count(db, "gc_FAM WHERE id = 3 AND xref_id = '@F3@' AND gcCHAN = '$changed'"))
        assertEquals(2, count(db, "gc_INDI WHERE id IN (4, 5) AND gcCHAN = '$changed'"))
        // Lucy cannot be a father; Mary becomes the mother in the same family
        assertEquals(409, status { link(db, 5, RelativeKind.FATHER, 7) })
        assertEquals(TreeFamily(3, husband = 4, wife = 2, children = listOf(TreeChild(5))), link(db, 5, RelativeKind.MOTHER, 2))
        // A second father is refused
        assertEquals(409, status { link(db, 5, RelativeKind.FATHER, 1) })
    }

    @Test
    fun aChildInTheFamilyOfAParent() = GlobalScope.promise {
        val db = database()
        // Lucy becomes a child of John and Mary
        val family = link(db, 7, RelativeKind.MOTHER, 2, family = 1)
        assertEquals(listOf(3, 8, 9, 7), family.children.map { it.id })
        // Only in one of the parent's families, and not when they are a child already
        assertEquals(409, status { link(db, 5, RelativeKind.FATHER, 1, family = 2) })
        assertEquals(409, status { link(db, 6, RelativeKind.FATHER, 1, family = 1) })
    }

    @Test
    fun partnerChildAndSibling() = GlobalScope.promise {
        val db = database()
        // Anna joins Peter's family without partner, as the mother of Tom
        assertEquals(TreeFamily(2, husband = 3, wife = 5, children = listOf(TreeChild(6))), link(db, 3, RelativeKind.PARTNER, 5, family = 2))
        assertEquals(409, status { link(db, 3, RelativeKind.PARTNER, 5) })
        // Lucy as Ken's child, in a new family; then Ken's brother or sister in a new family
        assertEquals(TreeFamily(3, husband = 4, children = listOf(TreeChild(7))), link(db, 4, RelativeKind.CHILD, 7))
        assertEquals(TreeFamily(4, children = listOf(TreeChild(4), TreeChild(1))), link(db, 4, RelativeKind.SIBLING, 1))
        // Lucy has parents now: unlink her first
        assertEquals(409, status { link(db, 6, RelativeKind.SIBLING, 7) })
        // A brother of Peter: in John and Mary's family
        val lucysFamily = treeFamily(db, 3)
        unlink(db, UnlinkRequest(7, lucysFamily.id), changed)
        assertEquals(listOf(3, 8, 9, 7), link(db, 3, RelativeKind.SIBLING, 7).children.map { it.id })
    }

    @Test
    fun unlinkKeepsOrRemovesTheFamily() = GlobalScope.promise {
        val db = database()
        // Tom leaves Peter's family: only Peter is left, so it goes
        assertEquals(true, unlink(db, UnlinkRequest(6, 2), changed).goes)
        assertEquals(0, count(db, "gc_FAM WHERE id = 2"))
        assertEquals(2, count(db, "gc_INDI WHERE id IN (3, 6) AND gcCHAN = '$changed'"))
        // Peter leaves his parents' family: it stays
        assertEquals(false, unlink(db, UnlinkRequest(3, 1), changed).goes)
        assertEquals(listOf(8, 9), treeFamily(db, 1).children.map { it.id })
        assertEquals(1, count(db, "gc_INDI WHERE id = 3"))
        assertEquals(409, status { unlink(db, UnlinkRequest(3, 1), changed) })
    }

    @Test
    fun childrenByBirthDate() = GlobalScope.promise {
        val db = database()
        // Only in one's own family
        assertEquals(409, status { sortChildren(db, SortChildrenRequest(3, 1), changed) })
        sortChildren(db, SortChildrenRequest(1, 1), changed)
        // Ann (1825), Peter (1830), then Bob without a date
        assertEquals(listOf(9, 3, 8), treeFamily(db, 1).children.map { it.id })
        assertEquals(1, count(db, "ai_edit_history WHERE table_name = 'gc_FAM' AND record_id = 1 AND detail = 'order of children'"))
    }
}
