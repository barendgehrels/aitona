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
import org.barend.aitona.testing.historyRows
import org.barend.aitona.tree.TreeChild
import org.barend.aitona.tree.TreeEvent
import org.barend.aitona.tree.TreeFamily
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(DelicateCoroutinesApi::class)
class RelativesTest {
    private val changed = "2026-12-07 10:00:00"

    /** John (1) and Mary (2) with their son Peter (3) in family 1; Ken (4) on his own, sex unknown */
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
        0 @I3@ INDI
        1 NAME Peter /Johnson/
        1 SEX M
        1 FAMC @F1@
        0 @I4@ INDI
        1 NAME Ken /Fisher/
        0 @F1@ FAM
        1 HUSB @I1@
        1 WIFE @I2@
        1 CHIL @I3@
        0 TRLR
    """.trimIndent()

    private fun database(): D1Database {
        val db = fakeD1()
        val imported = GedcomImporter().import(gedcom).database
        (SqlExport.createStatements() + SqlExport.inserts(imported)).forEach { db.asDynamic().exec(it) }
        return db
    }

    private suspend fun add(db: D1Database, request: AddRelativeRequest): AddRelativeResponse =
        relativeResponse(db, request.individual, addRelative(db, request, changed))

    private suspend fun count(db: D1Database, sql: String): Int {
        val row: dynamic = db.prepare("SELECT count(*) AS n FROM $sql").first<Any>().await()
        return row.n as Int
    }

    private suspend fun status(block: suspend () -> Unit): Int? =
        (runCatching { block() }.exceptionOrNull() as? ServiceException)?.status

    @Test
    fun parentsInTheFamilyOfBirth() = GlobalScope.promise {
        val db = database()
        // Peter has both parents
        assertEquals(409, status { add(db, AddRelativeRequest(3, RelativeKind.MOTHER, given = "Anna")) })

        // Ken has none: a new family, then the mother in the same one
        val father = add(db, AddRelativeRequest(4, RelativeKind.FATHER, given = "Nick", surname = "Fisher", sex = "F", birthDate = "1-2-1850", birthPlace = "Dover"))
        assertEquals(5, father.added.id)
        assertEquals("Nick Fisher", father.added.name)
        assertEquals("Fisher", father.added.surname)
        assertEquals("M", father.added.sex)  // a father, whatever was given
        assertEquals(TreeEvent("1 FEB 1850", "18500201e", "Dover"), father.added.birth)
        assertEquals(TreeFamily(2, husband = 5, children = listOf(TreeChild(4))), father.family)
        assertEquals(1, count(db, "gc_INDI WHERE id = 5 AND xref_id = '@I5@' AND gcCHAN = '$changed'"))
        assertEquals(1, count(db, "gc_FAM WHERE id = 2 AND xref_id = '@F2@'"))
        assertEquals(1, count(db, "gc_INDI WHERE id = 4 AND gcCHAN = '$changed'"))

        val mother = add(db, AddRelativeRequest(4, RelativeKind.MOTHER, given = "Maggie", deathDate = "1901"))
        assertEquals(TreeFamily(2, husband = 5, wife = 6, children = listOf(TreeChild(4))), mother.family)
        assertEquals(null, mother.added.birth)
        assertEquals("1901", mother.added.death?.date)
        assertEquals(listOf("Maggie"), listOf(mother.added.name))
    }

    @Test
    fun theHistoryHasTheNewRecords() = GlobalScope.promise {
        val db = database()
        addRelative(db, AddRelativeRequest(4, RelativeKind.FATHER, given = "Nick", birthDate = "1850"), changed, userId = 3)
        addRelative(db, AddRelativeRequest(4, RelativeKind.MOTHER, given = "Maggie"), changed, userId = 3)
        assertEquals(
            listOf(
                "3 insert gc_INDI 5 father of 4",
                "3 insert gc_FAM 2 null",
                "3 insert gc_EVEN 1 code, date",
                "3 insert gc_INDI 6 mother of 4",
                "3 update gc_FAM 2 members",
            ),
            historyRows(db),
        )
    }

    @Test
    fun partnerChildAndSibling() = GlobalScope.promise {
        val db = database()
        // A second wife for John: a new family
        val wife = add(db, AddRelativeRequest(1, RelativeKind.PARTNER, given = "Kate", sex = "F"))
        assertEquals(TreeFamily(2, husband = 1, wife = wife.added.id), wife.family)
        assertTrue(wife.person.events.isEmpty())

        // A child of John and Mary, after Peter
        val child = add(db, AddRelativeRequest(1, RelativeKind.CHILD, family = 1, given = "Alice", surname = "Johnson", sex = "F"))
        assertEquals(listOf(TreeChild(3), TreeChild(child.added.id)), child.family.children)

        // A brother of Peter: in his family too
        val brother = add(db, AddRelativeRequest(3, RelativeKind.SIBLING, given = "Henry", surname = "Johnson", sex = "M"))
        assertEquals(1, brother.family.id)
        assertEquals(listOf(3, child.added.id, brother.added.id), brother.family.children.map { it.id })

        // Ken (sex unknown): a child in a new family, Ken as husband; a sibling in a family without parents
        val ownChild = add(db, AddRelativeRequest(4, RelativeKind.CHILD, given = "Johnny"))
        assertEquals(TreeFamily(ownChild.family.id, husband = 4, children = listOf(TreeChild(ownChild.added.id))), ownChild.family)
        val sister = add(db, AddRelativeRequest(4, RelativeKind.SIBLING, given = "Nelly", sex = "F"))
        assertEquals(TreeFamily(sister.family.id, children = listOf(TreeChild(4), TreeChild(sister.added.id))), sister.family)

        // A partner of Ken, a man: Ken becomes the wife
        val partner = add(db, AddRelativeRequest(4, RelativeKind.PARTNER, given = "Gary", sex = "M"))
        assertEquals(TreeFamily(partner.family.id, husband = partner.added.id, wife = 4), partner.family)
    }

    @Test
    fun refused() = GlobalScope.promise {
        val db = database()
        assertEquals(400, status { add(db, AddRelativeRequest(4, RelativeKind.FATHER)) })
        assertEquals(400, status { add(db, AddRelativeRequest(4, RelativeKind.FATHER, given = "Nick", birthDate = "long ago")) })
        assertEquals(400, status { add(db, AddRelativeRequest(4, RelativeKind.FATHER, family = 1, given = "Nick")) })
        // Not a family of Ken
        assertEquals(409, status { add(db, AddRelativeRequest(4, RelativeKind.CHILD, family = 1, given = "Johnny")) })
        assertEquals(404, status { add(db, AddRelativeRequest(99, RelativeKind.CHILD, given = "Johnny")) })
        // Nothing was stored
        assertEquals(4, count(db, "gc_INDI"))
        assertEquals(1, count(db, "gc_FAM"))
    }

    @Test
    fun aPartnerInAFamilyWithoutPartner() = GlobalScope.promise {
        val db = database()
        // Ken gets a father: a family with only him as child and the father
        val father = add(db, AddRelativeRequest(4, RelativeKind.FATHER, given = "Nick"))
        // The father's wife, in that family: Ken's mother
        val wife = add(db, AddRelativeRequest(father.added.id, RelativeKind.PARTNER, family = father.family.id, given = "Maggie", sex = "F"))
        assertEquals(TreeFamily(father.family.id, husband = father.added.id, wife = wife.added.id, children = listOf(TreeChild(4))), wife.family)
        // That family has a partner now; John's family 1 has one anyway
        assertEquals(409, status { add(db, AddRelativeRequest(father.added.id, RelativeKind.PARTNER, family = father.family.id, given = "Kate")) })
        assertEquals(409, status { add(db, AddRelativeRequest(1, RelativeKind.PARTNER, family = 1, given = "Kate")) })
    }
}
