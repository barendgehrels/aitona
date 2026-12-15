package org.barend.aitona.person

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.await
import kotlinx.coroutines.promise
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.gedcom.exportGedcom
import org.barend.aitona.importer.GedcomImporter
import org.barend.aitona.importer.SqlExport
import org.barend.aitona.testing.fakeD1
import org.barend.aitona.testing.historyRows
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

@OptIn(DelicateCoroutinesApi::class)
class SourcesTest {
    private val changed = "2026-12-15 10:00:00"

    /** John (1) cites the church book (1), which is in the town archive (1) */
    private val gedcom = """
        0 HEAD
        0 @I1@ INDI
        1 NAME John /Johnson/
        1 SOUR @S1@
        2 PAGE p. 12
        0 @S1@ SOUR
        1 TITL Church book
        1 DATA
        2 EVEN BIRT, DEAT
        3 DATE FROM 1800 TO 1850
        3 PLAC Dover
        1 REPO @R1@
        2 CALN 7/12
        0 @R1@ REPO
        1 NAME Town archive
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

    private suspend fun status(block: suspend () -> Unit): Int? =
        (runCatching { block() }.exceptionOrNull() as? ServiceException)?.status

    @Test
    fun theDetailsOfASource() = GlobalScope.promise {
        val source = sourceDetails(database(), 1)
        assertEquals("Church book", source.title)
        assertEquals(listOf(RecordedEvent(1, "BIRT, DEAT", "FROM 1800 TO 1850", "Dover")), source.events)
        assertEquals(listOf(SourceRepository(1, 1, "7/12")), source.repositories)
        assertEquals(1, source.citations)
    }

    @Test
    fun aNewSourceWithANewRepository() = GlobalScope.promise {
        val db = database()
        val repository = saveRepository(db, RepositoryEdit(name = "State archive", address = "Main Street 1", city = "Dover", country = "England"), changed, 5)
        assertEquals(RepositorySummary(2, "State archive", "Main Street 1", "Dover", "England"), repositories(db).first { it.id == repository })
        val id = saveSource(
            db,
            SourceEdit(
                title = " Census 1851 ", author = "Registrar",
                events = listOf(RecordedEvent(events = "CENS", date = "1851")),
                repositories = listOf(SourceRepository(repository = repository, mediaType = "book")),
            ),
            changed, 5,
        )
        val source = sourceDetails(db, id)
        assertEquals("Census 1851", source.title)
        assertEquals(listOf("CENS"), source.events.map { it.events })
        assertEquals(listOf(SourceRepository(2, 2, "", "book")), source.repositories)
        assertEquals(1, count(db, "gc_SOUR WHERE id = $id AND xref_id = '@S$id@'"))
        assertEquals(listOf("5 insert gc_REPO 2 null", "5 insert gc_SOUR 2 null"), historyRows(db))
        // In the export too
        assertTrue("1 REPO @R2@\n2 CALN" !in exportGedcom(db, "2026-12-15", "x.ged"))
        assertTrue("0 @S2@ SOUR\n1 TITL Census 1851\n1 AUTH Registrar" in exportGedcom(db, "2026-12-15", "x.ged"))
    }

    @Test
    fun aChangeKeepsTheRowsWithAnId() = GlobalScope.promise {
        val db = database()
        val source = sourceDetails(db, 1)
        // The event changed, a second one; the repository removed
        val edit = SourceEdit(
            1, title = "Church book", publication = "Parish",
            events = listOf(source.events[0].copy(place = "Canterbury"), RecordedEvent(events = "MARR")),
        )
        saveSource(db, edit, changed, 5)
        val after = sourceDetails(db, 1)
        assertEquals(listOf(RecordedEvent(1, "BIRT, DEAT", "FROM 1800 TO 1850", "Canterbury"), RecordedEvent(2, "MARR")), after.events)
        assertEquals(emptyList(), after.repositories)
        assertEquals("Parish", after.publication)
        assertEquals(listOf("5 update gc_SOUR 1 publication, events, repositories"), historyRows(db))
        // Unchanged: nothing written
        saveSource(db, edit.copy(events = after.events), changed, 5)
        assertEquals(1, historyRows(db).size)
        // A row of another source is a conflict
        assertEquals(409, status { saveSource(db, edit.copy(events = listOf(RecordedEvent(99, "BIRT"))), changed) })
        assertEquals(400, status { saveSource(db, SourceEdit(title = " "), changed) })
    }

    @Test
    fun onlyWhatIsNotUsedCanBeDeleted() = GlobalScope.promise {
        val db = database()
        assertEquals(400, status { deleteSource(db, 1, changed) })
        assertEquals(400, status { deleteRepository(db, 1, changed) })
        // Without its citation, the source can go; then the repository
        deleteCitation(db, DeleteCitationRequest(1, 1), changed)
        deleteSource(db, 1, changed)
        assertEquals(0, count(db, "gc_SOUR"))
        assertEquals(0, count(db, "gc_EVEN_REC"))
        assertEquals(0, count(db, "gc_RCIT"))
        assertEquals(0, repositories(db).single().sources)
        saveRepository(db, RepositoryEdit(1, "Town archive", city = "Dover"), changed)
        assertEquals(1, count(db, "gc_ADDR"))
        deleteRepository(db, 1, changed)
        assertEquals(0, count(db, "gc_REPO"))
        assertEquals(0, count(db, "gc_ADDR"))
    }

    @Test
    fun aRepositoryAddressComesAndGoes() = GlobalScope.promise {
        val db = database()
        saveRepository(db, RepositoryEdit(1, "Town archive", city = "Dover"), changed)
        saveRepository(db, RepositoryEdit(1, "Town archive", city = "Canterbury"), changed)
        assertEquals("Canterbury", repositories(db).single().city)
        assertEquals(1, count(db, "gc_ADDR"))
        saveRepository(db, RepositoryEdit(1, "Town archive"), changed)
        assertEquals(0, count(db, "gc_ADDR"))
        assertEquals(1, repositories(db).single().sources)
    }

    @Test
    fun theEventAndTheRoleOfACitation() = GlobalScope.promise {
        val db = database()
        saveCitation(db, CitationRequest(1, CitationEdit(1, page = "p. 12", eventType = "BIRT", role = "WITN")), changed, 5)
        assertEquals(1, count(db, "gc_CIT WHERE id = 1 AND gcEVEN = 'BIRT' AND gcROLE = 'WITN'"))
        assertEquals(listOf("5 update gc_CIT 1 event, role"), historyRows(db))
        assertEquals(EditProblem.CITATION_FIELD_INVALID, citationProblem(CitationEdit(1, role = "a\nb")))
    }
}
