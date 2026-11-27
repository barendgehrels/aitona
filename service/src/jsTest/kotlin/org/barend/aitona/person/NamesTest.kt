package org.barend.aitona.person

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.await
import kotlinx.coroutines.promise
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.serviceJson
import org.barend.aitona.importer.PersonQuery
import org.barend.aitona.importer.Schema
import org.barend.aitona.testing.fakeD1
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.fail

@OptIn(DelicateCoroutinesApi::class)
class NamesTest {
    private val changed = "2026-12-06 10:15:00"

    /** John (1) with three names; the second has a citation */
    private fun database(): D1Database {
        val db = fakeD1()
        val exec: (String) -> Unit = { db.asDynamic().exec(it) }
        Schema.createStatements(Schema.tables).forEach(exec)
        exec("INSERT INTO gc_INDI (id, xref_id) VALUES (1, '@I1@'), (2, '@I2@')")
        exec(
            "INSERT INTO gc_NAME (id, indi_id, code, seq, gcName, gcGIVN, gcSURN, searchname) VALUES " +
                "(10, 1, 'NAME', 1, 'John /Johnson/', 'John', 'Johnson', 'John Johnson'), " +
                "(11, 1, 'NAME', 2, 'Jonathan /Johnson/ Sr', 'Jonathan', 'Johnson', 'Jonathan Johnson Sr'), " +
                "(12, 1, 'NAME', 3, 'John /Jonson/', 'John', 'Jonson', 'John Jonson'), " +
                "(20, 2, 'NAME', 1, 'Peter /Smith/', 'Peter', 'Smith', 'Peter Smith')",
        )
        exec("INSERT INTO gc_CIT (id) VALUES (100)")
        exec("INSERT INTO link_NAME_CIT (id, name_id, cit_id) VALUES (1, 11, 100)")
        return db
    }

    private suspend fun person(db: D1Database, id: Int): PersonResponse {
        val row: dynamic = db.prepare(PersonQuery.SQL).bind(id).first<Any>().await() ?: fail("no row")
        return serviceJson.decodeFromString<PersonResponse>(row.person as String)
    }

    private suspend fun count(db: D1Database, sql: String): Int {
        val row: dynamic = db.prepare("SELECT count(*) AS n FROM $sql").first<Any>().await()
        return row.n as Int
    }

    @Test
    fun editAddRemoveAndReorderInOneGo() = GlobalScope.promise {
        val db = database()
        assertEquals(1, person(db, 1).names[1].citations)
        val edits = listOf(
            NameEdit(12, "John", "Jonson"),            // unchanged, now the main name
            NameEdit(given = "Johnny", surname = "Johnson"),
            NameEdit(10, "John Henry", "Johnson"),     // changed
            // 11 removed, with its citation
        )
        saveNames(db, NamesRequest(1, edits), changed)
        val names = person(db, 1).names
        assertEquals(listOf("John /Jonson/", "Johnny /Johnson/", "John Henry /Johnson/"), names.map { it.gedcom })
        assertEquals(listOf("John Jonson", "Johnny Johnson", "John Henry Johnson"), names.map { it.name })
        assertEquals(12, names[0].id)
        assertEquals(10, names[2].id)
        assertEquals("John Henry", names[2].given)
        assertEquals(0, count(db, "gc_CIT"))
        assertEquals(0, count(db, "link_NAME_CIT"))
        assertEquals(0, count(db, "gc_NAME WHERE id = 11"))
        assertEquals(1, count(db, "gc_NAME WHERE indi_id = 2"))   // another individual's name stays
        assertEquals(1, count(db, "gc_INDI WHERE id = 1 AND gcCHAN = '$changed'"))
    }

    @Test
    fun nothingChangedIsNoStatement() {
        val stored = listOf(StoredName(10, "John /Johnson/", 1), StoredName(11, "Jonathan /Johnson/ Sr", 2))
        val edits = listOf(NameEdit(10, "John", "Johnson"), NameEdit(11, " Jonathan", "Johnson ", "Sr"))
        assertEquals(emptyList(), nameStatements(1, stored, edits, changed))
        // Only a new order: only the sequence
        val swapped = nameStatements(1, stored, edits.reversed(), changed)!!
        assertTrue(swapped.dropLast(1).all { it.sql.startsWith("UPDATE gc_NAME SET seq = ? WHERE") })
    }

    @Test
    fun aNameOfAnotherIndividualIsAConflict() = GlobalScope.promise {
        val db = database()
        assertNull(nameStatements(1, listOf(StoredName(10, "John /Johnson/", 1)), listOf(NameEdit(20, "Peter")), changed))
        val error = runCatching { saveNames(db, NamesRequest(1, listOf(NameEdit(20, "Peter", "Smith"))), changed) }.exceptionOrNull()
        assertEquals(409, (error as ServiceException).status)
        assertEquals("Peter /Smith/", person(db, 2).names.single().gedcom)
    }

    @Test
    fun changeDateAsTheImporterWritesIt() {
        assertEquals("2026-12-06 10:15:00", changeDate("2026-12-06T10:15:00.123Z"))
    }
}
