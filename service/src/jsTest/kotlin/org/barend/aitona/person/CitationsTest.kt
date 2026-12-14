package org.barend.aitona.person

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.await
import kotlinx.coroutines.promise
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.serviceJson
import org.barend.aitona.importer.GedcomImporter
import org.barend.aitona.importer.PersonQuery
import org.barend.aitona.importer.SqlExport
import org.barend.aitona.testing.fakeD1
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.fail

@OptIn(DelicateCoroutinesApi::class)
class CitationsTest {
    private val changed = "2026-12-12 14:00:00"

    /** John (1) with a cited name, birth and note; Peter (2) elsewhere; two sources */
    private val gedcom = """
        0 HEAD
        0 @I1@ INDI
        1 NAME John /Johnson/
        2 SOUR @S1@
        3 PAGE p. 1
        1 BIRT
        2 DATE 1822
        2 SOUR @S1@
        3 PAGE p. 12
        3 QUAY 3
        1 NOTE Organist
        2 SOUR @S2@
        1 SOUR @S2@
        2 PAGE folio 7
        0 @I2@ INDI
        1 NAME Peter /Smith/
        0 @S1@ SOUR
        1 TITL Church book
        0 @S2@ SOUR
        1 ABBR Census
        0 TRLR
    """.trimIndent()

    private fun database(): D1Database {
        val db = fakeD1()
        val imported = GedcomImporter().import(gedcom).database
        (SqlExport.createStatements() + SqlExport.inserts(imported)).forEach { db.asDynamic().exec(it) }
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

    private suspend fun status(block: suspend () -> Unit): Int? =
        (runCatching { block() }.exceptionOrNull() as? ServiceException)?.status

    @Test
    fun citationsAreShownWhereTheyBelong() = GlobalScope.promise {
        val john = person(db = database(), 1)
        assertEquals(listOf("Census" to "folio 7"), john.cited.map { it.title to it.page })
        assertEquals(listOf("p. 1"), john.names.single().cited.map { it.page })
        val birth = john.events.single().cited.single()
        assertEquals(listOf("Church book", "p. 12", "3"), listOf(birth.title, birth.page, birth.quality))
        assertEquals(listOf("Census"), john.notes.single().cited.map { it.title })
    }

    @Test
    fun addChangeMoveAndDelete() = GlobalScope.promise {
        val db = database()
        val citations = count(db, "gc_CIT")
        // Two more for John, last
        saveCitation(db, CitationRequest(1, CitationEdit(source = 1, page = " p. 99 ", quality = "2")), changed)
        saveCitation(db, CitationRequest(1, CitationEdit(source = 1)), changed)
        assertEquals(listOf("folio 7", "p. 99", null), person(db, 1).cited.map { it.page })
        assertEquals(1, count(db, "gc_INDI WHERE id = 1 AND gcCHAN = '$changed'"))

        val added = person(db, 1).cited[1]
        moveCitation(db, MoveCitationRequest(1, added.id, up = true), changed)
        assertEquals(listOf("p. 99", "folio 7", null), person(db, 1).cited.map { it.page })

        saveCitation(db, CitationRequest(1, CitationEdit(id = added.id, page = "p. 100", quality = "")), changed)
        assertEquals("p. 100", person(db, 1).cited.first().page)
        assertEquals(null, person(db, 1).cited.first().quality)

        deleteCitation(db, DeleteCitationRequest(1, added.id), changed)
        assertEquals(listOf("folio 7", null), person(db, 1).cited.map { it.page })
        assertEquals(citations + 1, count(db, "gc_CIT"))

        // On the note and the event
        val note = person(db, 1).notes.single()
        saveCitation(db, CitationRequest(1, CitationEdit(source = 1, note = note.id)), changed)
        assertEquals(listOf("Census", "Church book"), person(db, 1).notes.single().cited.map { it.title })
        val birth = person(db, 1).events.single()
        deleteCitation(db, DeleteCitationRequest(1, birth.cited.single().id, event = birth.id), changed)
        assertEquals(emptyList(), person(db, 1).events.single().cited)
    }

    @Test
    fun onlyWhatIsTheirs() = GlobalScope.promise {
        val db = database()
        val john = person(db, 1)
        val note = john.notes.single().id
        assertEquals(409, status { saveCitation(db, CitationRequest(2, CitationEdit(source = 1, note = note)), changed) })
        assertEquals(409, status { saveCitation(db, CitationRequest(2, CitationEdit(source = 1, name = john.names.single().id)), changed) })
        assertEquals(409, status { deleteCitation(db, DeleteCitationRequest(2, john.cited.single().id), changed) })
        // A citation of the name isn't one of the individual
        assertEquals(409, status { deleteCitation(db, DeleteCitationRequest(1, john.names.single().cited.single().id), changed) })
        assertEquals(409, status { saveCitation(db, CitationRequest(1, CitationEdit(source = 99)), changed) })
        assertEquals(400, status { saveCitation(db, CitationRequest(1, CitationEdit(source = 1, quality = "5")), changed) })
    }
}
