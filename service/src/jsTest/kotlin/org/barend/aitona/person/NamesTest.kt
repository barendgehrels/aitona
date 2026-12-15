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
import org.barend.aitona.testing.historyRows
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
    fun aWrongName() = GlobalScope.promise {
        val db = database()
        val names = person(db, 1).names
        val edits = names.map { NameEdit(it.id, it.given.orEmpty(), it.surname.orEmpty(), wrong = it.id == names.first().id) }
        saveNames(db, NamesRequest(1, edits), changed)
        assertEquals(listOf(true) + List(names.size - 1) { false }, person(db, 1).names.map { it.wrong })
        assertEquals(1, count(db, "ai_edit_history WHERE record_id = ${names.first().id} AND detail = 'wrong'"))
        // Not given: left as it is
        saveNames(db, NamesRequest(1, names.map { NameEdit(it.id, it.given.orEmpty(), it.surname.orEmpty()) }), changed)
        assertTrue(person(db, 1).names.first().wrong)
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
    fun theHistoryHasARowPerChangedName() = GlobalScope.promise {
        val db = database()
        val edits = listOf(
            NameEdit(12, "John", "Jonson"),            // unchanged, now the main name
            NameEdit(given = "Johnny", surname = "Johnson"),
            NameEdit(10, "John Henry", "Johnson"),     // changed
            // 11 removed
        )
        saveNames(db, NamesRequest(1, edits), changed, userId = 5)
        assertEquals(
            listOf(
                "5 delete gc_NAME 11 null",
                "5 update gc_NAME 12 order",
                "5 insert gc_NAME 21 given, surname",
                "5 update gc_NAME 10 given, order",
            ),
            historyRows(db),
        )
    }

    @Test
    fun theIndividualsOwnFields() = GlobalScope.promise {
        val db = database()
        val names = listOf(NameEdit(10, "John", "Johnson"), NameEdit(11, "Jonathan", "Johnson", "Sr"), NameEdit(12, "John", "Jonson"))
        val record = IndividualRecordEdit(sex = "M", xrefId = "JJ1", rin = " 77 ", rfn = "", afn = "AF-1", resn = "privacy")
        saveNames(db, NamesRequest(1, names, record = record), changed, userId = 5)
        val person = person(db, 1)
        assertEquals(listOf("M", "@JJ1@", "77", null, "AF-1", "privacy"), listOf(person.sex, person.xrefId, person.rin, person.rfn, person.afn, person.resn))
        assertEquals(listOf("5 update gc_INDI 1 sex, id, rin, afn, restriction"), historyRows(db))
        assertEquals(1, count(db, "gc_INDI WHERE id = 1 AND gcCHAN = '$changed'"))

        // The same again changes nothing; another's id is refused; an empty id is cleared
        saveNames(db, NamesRequest(1, names, record = record), changed, userId = 5)
        assertEquals(1, historyRows(db).size)
        val taken = runCatching { saveNames(db, NamesRequest(1, names, record = record.copy(xrefId = "@I2@")), changed) }
        assertEquals(400, (taken.exceptionOrNull() as? ServiceException)?.status)
        saveNames(db, NamesRequest(1, names, record = record.copy(xrefId = "")), changed)
        assertNull(person(db, 1).xrefId)
    }

    @Test
    fun recordProblems() {
        assertEquals(null, recordProblem(IndividualRecordEdit()))
        assertEquals(EditProblem.SEX_INVALID, recordProblem(IndividualRecordEdit(sex = "X")))
        assertEquals(EditProblem.XREF_INVALID, recordProblem(IndividualRecordEdit(xrefId = "I 12")))
        assertEquals(EditProblem.XREF_INVALID, recordProblem(IndividualRecordEdit(xrefId = "@" + "I".repeat(21) + "@")))
        assertEquals(null, recordProblem(IndividualRecordEdit(xrefId = "@I_12@")))
        assertEquals(EditProblem.RECORD_NUMBER_INVALID, recordProblem(IndividualRecordEdit(rin = "1\n2")))
        assertEquals(EditProblem.RESTRICTION_INVALID, recordProblem(IndividualRecordEdit(resn = "secret")))
        assertEquals("@I12@", normalizedXref(" I12 "))
        assertEquals("", normalizedXref("@@"))
    }

    @Test
    fun aNameTypeIsStored() = GlobalScope.promise {
        val db = database()
        saveNames(db, NamesRequest(1, listOf(NameEdit(10, "John", "Johnson", type = " maiden "), NameEdit(given = "Johnny", type = "fan"))), changed)
        assertEquals(listOf("maiden", "fan"), person(db, 1).names.map { it.type })
        saveNames(db, NamesRequest(1, person(db, 1).names.map { NameEdit(it.id, it.given.orEmpty(), it.surname.orEmpty()) }), changed)
        assertEquals(listOf(null, null), person(db, 1).names.map { it.type })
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
    fun referencesAreChangedAddedAndRemoved() = GlobalScope.promise {
        val db = database()
        val exec: (String) -> Unit = { db.asDynamic().exec(it) }
        exec("INSERT INTO gc_REFN (id, gcRefn, gcType) VALUES (30, 'R17', 'kate'), (31, 'B205', 'ken1970'), (32, '7', NULL)")
        exec("INSERT INTO link_INDI_REFN (indi_id, refn_id) VALUES (1, 30), (1, 31), (2, 32)")
        assertEquals(listOf(30, 31), person(db, 1).refns.map { it.id })
        val names = person(db, 1).names.map { NameEdit(it.id, it.given.orEmpty(), it.surname.orEmpty(), it.suffix.orEmpty()) }
        val refns = listOf(RefnEdit(31, " B206 ", ""), RefnEdit(value = "B1", type = "kate"))   // 30 removed
        saveNames(db, NamesRequest(1, names, refns), changed)
        val stored = person(db, 1).refns
        assertEquals(listOf(PersonRefn("B206", null, 31), PersonRefn("B1", "kate", stored[1].id)), stored)
        assertEquals(0, count(db, "gc_REFN WHERE id = 30"))            // the trigger deleted the record
        assertEquals(1, count(db, "gc_REFN WHERE id = 32"))            // another individual's stays
        assertEquals(1, count(db, "gc_INDI WHERE id = 1 AND gcCHAN = '$changed'"))
        // Without references in the request, they stay
        saveNames(db, NamesRequest(1, names), changed)
        assertEquals(2, person(db, 1).refns.size)
    }

    @Test
    fun aReferenceOfAnotherIndividualIsAConflict() {
        assertNull(refnStatements(1, listOf(StoredRefn(30, "R17")), listOf(RefnEdit(32, "7"))))
        assertEquals(emptyList(), refnStatements(1, listOf(StoredRefn(30, "R17", "kate")), listOf(RefnEdit(30, " R17", "kate "))))
    }

    @Test
    fun aReferenceNeedsAValueOnOneLine() {
        assertEquals(EditProblem.REFN_EMPTY, refnsProblem(listOf(RefnEdit(value = " ", type = "kate"))))
        assertEquals(EditProblem.REFN_INVALID, refnsProblem(listOf(RefnEdit(value = "a\nb"))))
        assertEquals(EditProblem.REFN_TWICE, refnsProblem(listOf(RefnEdit(1, "a"), RefnEdit(1, "b"))))
        assertNull(refnsProblem(listOf(RefnEdit(value = "B205", type = ""))))
    }

    @Test
    fun changeDateAsTheImporterWritesIt() {
        assertEquals("2026-12-06 10:15:00", changeDate("2026-12-06T10:15:00.123Z"))
    }

    @Test
    fun whereNamesAndTheIndividualAreUsed() = GlobalScope.promise {
        val db = database()
        // "J. Johnson" in the fan; John left out of the family chart
        val names = person(db, 1).names.map { NameEdit(it.id, it.given.orEmpty(), it.surname.orEmpty(), useIn = if (it.id == 12) "Fan" else null) }
        saveNames(db, NamesRequest(1, names, useIn = "-family"), changed)
        val john = person(db, 1)
        assertEquals(listOf(null, null, "fan"), john.names.map { it.useIn })
        assertEquals("-family", john.useIn)
        // Left out (null): as it is; empty: cleared
        saveNames(db, NamesRequest(1, john.names.map { NameEdit(it.id, it.given.orEmpty(), it.surname.orEmpty()) }), changed)
        assertEquals("fan", person(db, 1).names[2].useIn)
        saveNames(db, NamesRequest(1, john.names.map { NameEdit(it.id, it.given.orEmpty(), it.surname.orEmpty(), useIn = "") }, useIn = ""), changed)
        assertEquals(listOf(null, null, null), person(db, 1).names.map { it.useIn })
        assertNull(person(db, 1).useIn)
        // A new name, checked
        saveNames(db, NamesRequest(1, john.names.map { NameEdit(it.id, it.given.orEmpty(), it.surname.orEmpty()) } + NameEdit(given = "J.", surname = "Johnson", useIn = "family")), changed)
        assertEquals("family", person(db, 1).names.last().useIn)
    }

    @Test
    fun aChartShowsOneName() {
        val twice = listOf(NameEdit(10, "John", "Johnson", useIn = "fan"), NameEdit(12, "John", "Jonson", useIn = "fan, family"))
        assertEquals(EditProblem.NAME_USE_TWICE, NamesRequest(1, twice).problem())
        val wrong = NamesRequest(1, listOf(NameEdit(10, "John", "Johnson")), useIn = "fan, -fan")
        assertEquals(EditProblem.USE_IN_INVALID, wrong.problem())
        assertNull(NamesRequest(1, listOf(NameEdit(10, "John", "Johnson", useIn = "fan")), useIn = "-family").problem())
    }
}
