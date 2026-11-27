package org.barend.aitona.cli

import org.barend.aitona.importer.GedcomImporter
import org.barend.aitona.importer.ImportOptions
import java.io.File
import java.nio.file.Files
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class MediaUploadTest {
    private val dir = Files.createTempDirectory("media").toFile()

    private fun file(path: String) = File(dir, path).apply { parentFile.mkdirs(); writeText(path) }

    @Test
    fun findsFilesRelativeOrInTheMediaDirectory() {
        val gedcomDir = File(dir, "tree").apply { mkdirs() }
        val media = File(dir, "media").apply { mkdirs() }
        val relative = file("tree/photos/opa.jpg")
        val byPath = file("media/Photos/oma.jpg")
        val byName = file("media/elsewhere.jpg")
        val absolute = file("absolute.png")

        assertEquals(relative, resolveMediaFile("photos/opa.jpg", gedcomDir, media))
        assertEquals(relative, resolveMediaFile("photos\\opa.jpg", gedcomDir, media))   // Windows
        assertEquals(byPath, resolveMediaFile("C:\\Photos\\oma.jpg", gedcomDir, media))
        assertEquals(byName.canonicalFile, resolveMediaFile("C:\\Old\\Scans\\elsewhere.jpg", gedcomDir, media)?.canonicalFile)
        assertEquals(absolute, resolveMediaFile(absolute.path, gedcomDir, null))
        assertNull(resolveMediaFile("C:\\Old\\elsewhere.jpg", gedcomDir, null))
    }

    @Test
    fun distinctFilesOfTheGedcom() {
        val gedcom = """
            0 HEAD
            0 @I1@ INDI
            1 OBJE
            2 FILE photos/opa.jpg
            2 FORM jpg
            0 @I2@ INDI
            1 OBJE
            2 FILE photos/opa.jpg
            1 OBJE
            2 FILE letter.pdf
            0 TRLR
        """.trimIndent() + "\n"
        val db = GedcomImporter(ImportOptions()).import(gedcom.toByteArray()).database
        assertEquals(listOf("photos/opa.jpg" to "jpg", "letter.pdf" to null), mediaFiles(db))
    }

    @Test
    fun sha256() {
        val f = file("abc.txt").apply { writeText("abc") }
        assertEquals("ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad", sha256Of(f))
    }
}
