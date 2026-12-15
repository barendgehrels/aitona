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
import org.barend.aitona.testing.historyRows
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlin.test.fail

@OptIn(DelicateCoroutinesApi::class)
class MediaTest {
    private val changed = "2026-12-06 16:00:00"
    private val sha = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"

    /** John (1) and Mary (2) share the photo record O1, which has a note; Peter (3) has none */
    private val gedcom = """
        0 HEAD
        0 @I1@ INDI
        1 NAME John /Johnson/
        1 OBJE @O1@
        0 @I2@ INDI
        1 NAME Mary /Smith/
        1 OBJE @O1@
        0 @I3@ INDI
        1 NAME Peter /Smith/
        0 @O1@ OBJE
        1 FILE photos/wedding.jpg
        2 FORM jpg
        1 TITL Wedding
        1 NOTE In the garden
        0 TRLR
    """.trimIndent()

    private fun database(): D1Database {
        val db = fakeD1()
        val imported = GedcomImporter().import(gedcom).database
        (SqlExport.createStatements() + SqlExport.inserts(imported)).forEach { db.asDynamic().exec(it) }
        db.asDynamic().exec(
            "INSERT INTO ai_media (file, r2_key, display_key, content_type, sha256) VALUES " +
                "('aitona/ba7816bf8f01/opa.jpg', 'original/$sha', 'display/$sha.webp', 'image/jpeg', '$sha')",
        )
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
    fun addChangeAndDelete() = GlobalScope.promise {
        val db = database()
        addMedia(db, 3, "aitona/ba7816bf8f01/opa.jpg", "jpg", "Opa", null, changed)
        val added = person(db, 3).media.single()
        assertEquals("Opa", added.title)
        assertEquals(sha, added.sha256)
        assertTrue(added.display)
        assertFalse(added.shared)
        assertEquals(1, count(db, "gc_INDI WHERE id = 3 AND gcCHAN = '$changed'"))

        changeMedia(db, ChangeMediaRequest(3, added.id, " Opa in 1920 "), changed)
        assertEquals("Opa in 1920", person(db, 3).media.single().title)

        deleteMedia(db, DeleteMediaRequest(3, added.id), changed)
        assertTrue(person(db, 3).media.isEmpty())
        assertEquals(0, count(db, "gc_OBJE WHERE id = ${added.id}"))
        // The file stays stored
        assertEquals(1, count(db, "ai_media"))
    }

    @Test
    fun theDateOfAnImage() = GlobalScope.promise {
        val db = database()
        addMedia(db, 3, "aitona/ba7816bf8f01/opa.jpg", "jpg", "Opa", "1920", changed)
        assertEquals("1920", person(db, 3).media.single().date)
        changeMedia(db, ChangeMediaRequest(3, person(db, 3).media.single().id, "Opa", "15 MAY 1920"), changed)
        assertEquals("15 MAY 1920", person(db, 3).media.single().date)
        assertEquals(400, status { changeMedia(db, ChangeMediaRequest(3, person(db, 3).media.single().id, "Opa", "soon"), changed) })
    }

    @Test
    fun aSharedPhotoIsOnlyUnlinked() = GlobalScope.promise {
        val db = database()
        val wedding = person(db, 1).media.single()
        assertTrue(wedding.shared)
        changeMedia(db, ChangeMediaRequest(1, wedding.id, "Our wedding"), changed)
        assertEquals("Our wedding", person(db, 2).media.single().title)

        deleteMedia(db, DeleteMediaRequest(1, wedding.id), changed)
        assertTrue(person(db, 1).media.isEmpty())
        assertFalse(person(db, 2).media.single().shared)
        assertEquals(1, count(db, "gc_NOTE"))

        // Now Mary's only: it goes, with its note
        deleteMedia(db, DeleteMediaRequest(2, wedding.id), changed)
        assertEquals(0, count(db, "gc_OBJE"))
        assertEquals(0, count(db, "gc_NOTE"))
        assertEquals(0, count(db, "link_OBJE_NOTE"))
    }

    @Test
    fun notesOfAnImage() = GlobalScope.promise {
        val db = database()
        val wedding = person(db, 1).media.single()
        assertEquals(listOf("In the garden"), wedding.notes.map { it.text })

        saveNote(db, NoteRequest(1, NoteEdit(media = wedding.id, text = "Taken in May")), changed)
        // The image is shared, and so are its notes
        assertEquals(listOf("In the garden", "Taken in May"), person(db, 2).media.single().notes.map { it.text })
        val added = person(db, 1).media.single().notes.last()
        saveNote(db, NoteRequest(1, NoteEdit(id = added.id, media = wedding.id, text = "Taken in June")), changed)
        assertEquals("Taken in June", person(db, 1).media.single().notes.last().text)

        moveNote(db, MoveNoteRequest(1, added.id!!, up = true, media = wedding.id), changed)
        assertEquals(listOf("Taken in June", "In the garden"), person(db, 1).media.single().notes.map { it.text })
        deleteNote(db, DeleteNoteRequest(1, added.id!!, media = wedding.id), changed)
        assertEquals(listOf("In the garden"), person(db, 1).media.single().notes.map { it.text })
        assertEquals(0, count(db, "gc_NOTE WHERE id = ${added.id}"))

        // Not Peter's image, and a note of the image isn't one of the individual
        assertEquals(409, status { saveNote(db, NoteRequest(3, NoteEdit(media = wedding.id, text = "x")), changed) })
        val garden = person(db, 1).media.single().notes.single()
        assertEquals(409, status { deleteNote(db, DeleteNoteRequest(1, garden.id!!), changed) })
    }

    @Test
    fun theNotesOfAnImageGoWithIt() = GlobalScope.promise {
        val db = database()
        addMedia(db, 3, "aitona/ba7816bf8f01/opa.jpg", "jpg", "Opa", null, changed)
        val opa = person(db, 3).media.single()
        saveNote(db, NoteRequest(3, NoteEdit(media = opa.id, text = "Found in an attic")), changed)
        val notes = count(db, "gc_NOTE")
        deleteMedia(db, DeleteMediaRequest(3, opa.id), changed)
        assertEquals(notes - 1, count(db, "gc_NOTE"))
    }

    @Test
    fun refused() = GlobalScope.promise {
        val db = database()
        val wedding = person(db, 1).media.single()
        assertEquals(409, status { changeMedia(db, ChangeMediaRequest(3, wedding.id, "x"), changed) })
        assertEquals(409, status { deleteMedia(db, DeleteMediaRequest(3, wedding.id), changed) })
        assertEquals(404, status { deleteMedia(db, DeleteMediaRequest(99, wedding.id), changed) })
        assertEquals(400, status { changeMedia(db, ChangeMediaRequest(1, wedding.id, "x".repeat(MAX_MEDIA_TITLE_LENGTH + 1)), changed) })
    }

    @Test
    fun arrowsOnASharedPhoto() = GlobalScope.promise {
        val db = database()
        val wedding = person(db, 1).media.single()
        assertEquals(listOf(1, 2), wedding.people.map { it.id })
        assertFalse(wedding.people.any { it.hasArrow })

        // Mary stands left of John: the people go from left to right
        setArrow(db, MediaArrowRequest(1, wedding.id, 1, 0.7, 0.4))
        setArrow(db, MediaArrowRequest(1, wedding.id, 2, 0.2, 0.5))
        val people = person(db, 2).media.single().people
        assertEquals(listOf(MediaPerson(2, 0.2, 0.5), MediaPerson(1, 0.7, 0.4)), people)

        // Moved, then removed
        setArrow(db, MediaArrowRequest(1, wedding.id, 2, 0.9, 0.5))
        assertEquals(listOf(1, 2), person(db, 1).media.single().people.map { it.id })
        setArrow(db, MediaArrowRequest(1, wedding.id, 2))
        assertEquals(listOf(MediaPerson(1, 0.7, 0.4), MediaPerson(2)), person(db, 1).media.single().people)
        assertEquals(1, count(db, "ai_arrow"))
    }

    @Test
    fun sharedWithSomeoneElse() = GlobalScope.promise {
        val db = database()
        addMedia(db, 3, "aitona/ba7816bf8f01/opa.jpg", "jpg", "Opa", null, changed)
        val opa = person(db, 3).media.single()

        // John is on Peter's photo too
        linkMediaPerson(db, MediaPersonRequest(3, opa.id, 1), changed)
        linkMediaPerson(db, MediaPersonRequest(3, opa.id, 1), changed) // twice: still once
        assertEquals(listOf(3, 1), person(db, 3).media.single().people.map { it.id })
        assertTrue(person(db, 3).media.single().shared)
        assertEquals(2, person(db, 1).media.size)
        setArrow(db, MediaArrowRequest(3, opa.id, 1, 0.5, 0.5))

        // No longer: his arrow goes with the link, the photo stays Peter's
        linkMediaPerson(db, MediaPersonRequest(3, opa.id, 1, remove = true), changed)
        assertEquals(listOf(MediaPerson(3)), person(db, 3).media.single().people)
        assertEquals(1, person(db, 1).media.size)
        assertEquals(0, count(db, "ai_arrow"))
    }

    @Test
    fun theHistoryOfLinksAndArrows() = GlobalScope.promise {
        val db = database()
        val history = History(4, changed)
        addMedia(db, 3, "aitona/ba7816bf8f01/opa.jpg", "jpg", "Opa", null, changed, userId = 4)
        val opa = person(db, 3).media.single().id
        linkMediaPerson(db, MediaPersonRequest(3, opa, 1), changed, userId = 4)
        setArrow(db, MediaArrowRequest(3, opa, 1, 0.5, 0.5), history)
        setArrow(db, MediaArrowRequest(3, opa, 1, 0.6, 0.5), history)
        setArrow(db, MediaArrowRequest(3, opa, 1), history)
        setArrow(db, MediaArrowRequest(3, opa, 1), history) // no arrow to remove: nothing to say
        linkMediaPerson(db, MediaPersonRequest(3, opa, 1, remove = true), changed, userId = 4)
        deleteMedia(db, DeleteMediaRequest(3, opa), changed, userId = 4)
        assertEquals(
            listOf(
                "4 insert gc_OBJE $opa file, title, link to individual 3",
                "4 insert gc_OBJE $opa link to individual 1",
                "4 insert gc_OBJE $opa arrow to individual 1",
                "4 update gc_OBJE $opa arrow to individual 1",
                "4 delete gc_OBJE $opa arrow to individual 1",
                "4 delete gc_OBJE $opa link to individual 1",
                "4 delete gc_OBJE $opa link to individual 3",
            ),
            historyRows(db),
        )
    }

    @Test
    fun arrowsRefused() = GlobalScope.promise {
        val db = database()
        val wedding = person(db, 1).media.single()
        assertEquals(400, status { setArrow(db, MediaArrowRequest(1, wedding.id, 2, 1.5, 0.5)) })
        assertEquals(400, status { setArrow(db, MediaArrowRequest(1, wedding.id, 2, 0.5, null)) })
        // Peter isn't on the photo, and the photo isn't Peter's
        assertEquals(409, status { setArrow(db, MediaArrowRequest(1, wedding.id, 3, 0.5, 0.5)) })
        assertEquals(409, status { linkMediaPerson(db, MediaPersonRequest(3, wedding.id, 1), changed) })
        assertEquals(404, status { linkMediaPerson(db, MediaPersonRequest(1, wedding.id, 99), changed) })
    }

    @Test
    fun portraits() = GlobalScope.promise {
        val db = database()
        addMedia(db, 1, "aitona/ba7816bf8f01/opa.jpg", "jpg", "Opa", null, changed)
        val (wedding, opa) = person(db, 1).media
        assertFalse(wedding.portrait)

        // The wedding photo, cropped to John; Mary's link to it is not her portrait
        val john = Crop(0.5, 0.1, 0.3, 0.4)
        setPortrait(db, MediaPortraitRequest(1, wedding.id, crop = john), changed)
        assertEquals(listOf(true to john, false to null), person(db, 1).media.map { it.portrait to it.crop })
        assertFalse(person(db, 2).media.single().portrait)

        // Another one: at most one portrait
        setPortrait(db, MediaPortraitRequest(1, opa.id), changed)
        assertEquals(listOf(false to null, true to null), person(db, 1).media.map { it.portrait to it.crop })

        // No longer
        setPortrait(db, MediaPortraitRequest(1, opa.id, portrait = false), changed)
        assertFalse(person(db, 1).media.any { it.portrait })
    }

    @Test
    fun portraitsRefused() = GlobalScope.promise {
        val db = database()
        val wedding = person(db, 1).media.single()
        assertEquals(400, status { setPortrait(db, MediaPortraitRequest(1, wedding.id, crop = Crop(0.8, 0.0, 0.3, 0.5)), changed) })
        assertEquals(409, status { setPortrait(db, MediaPortraitRequest(3, wedding.id), changed) })
    }
}
