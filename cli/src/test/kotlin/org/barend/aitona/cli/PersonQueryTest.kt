package org.barend.aitona.cli

import kotlinx.serialization.json.Json
import org.barend.aitona.importer.GedcomImporter
import org.barend.aitona.importer.ImportOptions
import org.barend.aitona.importer.PersonQuery
import org.barend.aitona.person.PersonResponse
import java.io.File
import java.nio.file.Files
import java.sql.DriverManager
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** The person query on SQLite (as D1 runs it), decoded with core's PersonResponse (as the apps do). */
class PersonQueryTest {
    private fun database(gedcom: String): File {
        val output = File(Files.createTempDirectory("person").toFile(), "person.sqlite")
        SqliteWriter.write(GedcomImporter(ImportOptions()).import(File(gedcom).readBytes()).database, output)
        return output
    }

    private fun person(database: File, id: Int): PersonResponse? {
        val json = DriverManager.getConnection("jdbc:sqlite:${database.path}").use { c ->
            c.prepareStatement(PersonQuery.SQL).use { s ->
                s.setInt(1, id)
                s.executeQuery().use { rs -> if (rs.next()) rs.getString("person") else null }
            }
        } ?: return null
        return Json.decodeFromString<PersonResponse>(json)
    }

    private val sample by lazy { database("../data/sample/555SAMPLE.GED") }

    @Test
    fun robert() {
        val robert = person(sample, 1)!!
        assertEquals("@I1@", robert.xrefId)
        assertEquals("M", robert.sex)
        assertEquals("Robert Eugene Williams", robert.names.first().name)
        assertEquals("Williams", robert.names.first().surname)
        val codes = robert.events.map { it.code }
        assertTrue("BIRT" in codes && "DEAT" in codes && "MARR" in codes, "$codes")
        // By date: born first
        assertEquals("BIRT", codes.first())
        val marriage = robert.events.first { it.code == "MARR" }
        assertEquals(1, marriage.family)
        assertNull(robert.events.first { it.code == "BIRT" }.family)
    }

    @Test
    fun unknownIndividual() {
        assertNull(person(sample, 999))
    }

    @Test
    fun notesMediaAndEventNotes() {
        val gedcom = File(Files.createTempDirectory("person").toFile(), "notes.ged")
        gedcom.writeText(
            """
            0 HEAD
            1 CHAR UTF-8
            0 @I1@ INDI
            1 NAME Anna /Smith/
            1 SEX F
            1 OCCU organist
            2 DATE 1700
            2 NOTE In the church of Arnstadt
            1 NOTE Own note
            1 OBJE
            2 FILE anna.jpg
            2 FORM jpg
            2 TITL Portrait
            1 FAMS @F1@
            0 @I2@ INDI
            1 NAME Bob /Jones/
            1 FAMS @F1@
            0 @F1@ FAM
            1 HUSB @I2@
            1 WIFE @I1@
            1 NOTE Family note
            0 TRLR
            """.trimIndent() + "\n",
        )
        val anna = person(database(gedcom.path), 1)!!
        val occupation = anna.events.single { it.code == "OCCU" }
        assertEquals("organist", occupation.attribute)
        assertEquals(listOf("In the church of Arnstadt"), occupation.notes.map { it.text })
        assertEquals(listOf("Own note" to null, "Family note" to 1), anna.notes.map { it.text to it.family })
        assertEquals("Portrait", anna.media.single().title)
        assertEquals("anna.jpg", anna.media.single().file)
        assertNull(anna.media.single().sha256)   // not uploaded
    }

    @Test
    fun uploadedMediaHasItsFile() {
        val gedcom = File(Files.createTempDirectory("person").toFile(), "media.ged")
        gedcom.writeText("0 HEAD\n0 @I1@ INDI\n1 OBJE\n2 FILE anna.jpg\n1 OBJE\n2 FILE letter.pdf\n0 TRLR\n")
        val db = database(gedcom.path)
        DriverManager.getConnection("jdbc:sqlite:${db.path}").use { c ->
            c.createStatement().use {
                it.execute(
                    "INSERT INTO ai_media (file, r2_key, display_key, content_type, width, height, sha256) VALUES " +
                        "('anna.jpg', 'original/aa', 'display/aa.webp', 'image/jpeg', 2000, 1500, 'aa'), " +
                        "('letter.pdf', 'original/bb', NULL, 'application/pdf', NULL, NULL, 'bb')",
                )
            }
        }
        val (photo, letter) = person(db, 1)!!.media
        assertEquals("aa", photo.sha256)
        assertTrue(photo.display)
        assertEquals(2000, photo.width)
        assertEquals("bb", letter.sha256)
        assertEquals("application/pdf", letter.contentType)
        assertFalse(letter.display)
    }
}
