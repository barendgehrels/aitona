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
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

@OptIn(DelicateCoroutinesApi::class)
class NotesTest {
    private val changed = "2026-12-06 14:00:00"

    /**
     * John (1) married to Mary (2) in family 1, Peter (3) elsewhere. John has an own note with a
     * source, and shares the note record N1 with Mary; the family, John's birth and his second
     * name have a note too.
     */
    private val gedcom = """
        0 HEAD
        0 @I1@ INDI
        1 NAME John /Johnson/
        1 NAME Jonathan /Johnson/
        2 NOTE Called so in church
        1 BIRT
        2 DATE 1822
        2 NOTE Born at home
        1 NOTE Organist
        2 CONT in Weston
        2 SOUR @S1@
        1 NOTE @N1@
        1 FAMS @F1@
        0 @I2@ INDI
        1 NAME Mary /Smith/
        1 NOTE @N1@
        1 FAMS @F1@
        0 @I3@ INDI
        1 NAME Peter /Smith/
        0 @F1@ FAM
        1 HUSB @I1@
        1 WIFE @I2@
        1 NOTE Married in the rain
        0 @N1@ NOTE Both emigrated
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

    private fun PersonResponse.note(text: String): PersonNote = notes.single { it.text.orEmpty().startsWith(text) }

    @Test
    fun addChangeAndDelete() = GlobalScope.promise {
        val db = database()
        val own = person(db, 1).note("Organist")
        assertEquals("Organist\nin Weston", own.text)
        assertEquals(1, own.citations)
        assertFalse(own.shared)

        // New, with Windows line ends and trailing spaces
        saveNote(db, NoteRequest(1, NoteEdit(text = "First line  \r\nSecond line\r\n")), changed)
        assertEquals("First line\nSecond line", person(db, 1).note("First").text)
        assertEquals(1, count(db, "gc_INDI WHERE id = 1 AND gcCHAN = '$changed'"))

        // Changed: the source stays
        saveNote(db, NoteRequest(1, NoteEdit(id = own.id, text = "Organist in Easton")), changed)
        assertEquals(1, person(db, 1).note("Organist in Easton").citations)

        // Deleted: with its source
        deleteNote(db, DeleteNoteRequest(1, own.id!!), changed)
        assertTrue(person(db, 1).notes.none { it.text.orEmpty().startsWith("Organist") })
        assertEquals(0, count(db, "gc_CIT"))
        assertEquals(0, count(db, "gc_NOTE WHERE id = ${own.id}"))
    }

    @Test
    fun aSharedNoteChangesForBothAndIsOnlyUnlinked() = GlobalScope.promise {
        val db = database()
        val shared = person(db, 1).note("Both")
        assertTrue(shared.shared)
        saveNote(db, NoteRequest(1, NoteEdit(id = shared.id, text = "Both emigrated in 1850")), changed)
        assertEquals("Both emigrated in 1850", person(db, 2).note("Both").text)

        deleteNote(db, DeleteNoteRequest(1, shared.id!!), changed)
        assertTrue(person(db, 1).notes.none { it.id == shared.id })
        val forMarie = person(db, 2).note("Both")
        assertFalse(forMarie.shared)
    }

    @Test
    fun familyNotes() = GlobalScope.promise {
        val db = database()
        val rain = person(db, 2).note("Married")
        assertEquals(1, rain.family)
        saveNote(db, NoteRequest(2, NoteEdit(family = 1, text = "Three children")), changed)
        assertEquals(1, person(db, 1).note("Three").family)
        assertEquals(1, count(db, "gc_FAM WHERE id = 1 AND gcCHAN = '$changed'"))
        // Not Peter's family, nor his note
        assertEquals(409, status { saveNote(db, NoteRequest(3, NoteEdit(family = 1, text = "x")), changed) })
        assertEquals(409, status { deleteNote(db, DeleteNoteRequest(3, rain.id!!), changed) })
        assertEquals(400, status { saveNote(db, NoteRequest(1, NoteEdit(text = " \n ")), changed) })
        assertEquals(404, status { saveNote(db, NoteRequest(99, NoteEdit(text = "x")), changed) })
    }

    @Test
    fun theNotesOfADeletedEventOrNameGoWithIt() = GlobalScope.promise {
        val db = database()
        val notes = count(db, "gc_NOTE")
        val birth = person(db, 1).events.single { it.code == "BIRT" }
        assertEquals(listOf("Born at home"), birth.notes)
        deleteEvent(db, DeleteEventRequest(1, birth.id), changed)
        assertEquals(notes - 1, count(db, "gc_NOTE"))

        val names = person(db, 1).names
        saveNames(db, NamesRequest(1, listOf(NameEdit(names[0].id, "John", "Johnson"))), changed)
        assertEquals(notes - 2, count(db, "gc_NOTE"))
        assertEquals(0, count(db, "gc_NOTE WHERE gcNote LIKE 'Called%'"))
    }
}
