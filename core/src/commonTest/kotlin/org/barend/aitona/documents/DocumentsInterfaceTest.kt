package org.barend.aitona.documents

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class DocumentsInterfaceTest {
    @Test
    fun onlyPlainNamesAreDocumentsOrFolders() {
        assertTrue(isValidDocumentName("2026-11-newsletter.pdf"))
        assertTrue(isValidDocumentName("Nieuwsbrief november.pdf"))
        assertFalse(isValidDocumentName(""))
        assertFalse(isValidDocumentName("index.json"))
        assertFalse(isValidDocumentName(".."))
        assertFalse(isValidDocumentName("sub/x.pdf"))
        assertFalse(isValidDocumentName("a\\b.pdf"))
        assertFalse(isValidDocumentName(".hidden"))
        assertFalse(isValidDocumentName("a\nb.pdf"))
        assertFalse(isValidDocumentName("x".repeat(201)))
    }

    @Test
    fun aPathIsPlainNamesNotTooDeep() {
        assertTrue(isValidDocumentPath("x.pdf"))
        assertTrue(isValidDocumentPath("graves/bach/x.jpg"))
        assertFalse(isValidDocumentPath("../media/original/x"))
        assertFalse(isValidDocumentPath("graves//x.jpg"))
        assertFalse(isValidDocumentPath("/x.pdf"))
        assertFalse(isValidDocumentPath(List(MAX_DOCUMENT_DEPTH + 1) { "f" }.joinToString("/") + "/x.pdf"))
    }

    private val index = DocumentsIndex(
        folders = listOf(
            DocumentFolder(
                "newsletters", "Newsletters",
                documents = listOf(
                    DocumentEntry("old.pdf", "Old", "2025-01-10"),
                    DocumentEntry("undated.pdf", "Undated"),
                    DocumentEntry("new.pdf", "New", "2026-11-15"),
                    DocumentEntry("../secret", "Escape", "2026-12-01"),
                    DocumentEntry("untitled.pdf", " ", "2026-12-01"),
                ),
            ),
            DocumentFolder(
                "graves", "Graves",
                folders = listOf(DocumentFolder("bach", "Bach", documents = listOf(DocumentEntry("eisenach.jpg", "Eisenach")))),
            ),
            DocumentFolder("..", "Escape"),
            DocumentFolder("graves", "Graves again"),
        ),
        documents = listOf(DocumentEntry("about.pdf", "About")),
    )

    @Test
    fun foldersAndDocumentsInTheOrderOfTheIndex() {
        val shown = shownIndex(index)
        assertEquals(listOf("newsletters", "graves"), shown.folders.map { it.folder })
        assertEquals(listOf("old.pdf", "undated.pdf", "new.pdf"), shown.folders[0].documents.map { it.file })
        assertEquals("Graves", shown.folders[1].title)
    }

    @Test
    fun theIndexKnowsEveryPath() {
        assertEquals(
            setOf("about.pdf", "newsletters/new.pdf", "newsletters/old.pdf", "newsletters/undated.pdf", "graves/bach/eisenach.jpg"),
            documentPaths(shownIndex(index)),
        )
    }

    @Test
    fun aFolderIsFoundByItsPath() {
        val shown = shownIndex(index)
        assertEquals("Bach", shown.folderAt(listOf("graves", "bach"))?.title)
        assertNull(shown.folderAt(listOf("graves", "nobody")))
        assertNull(shown.folderAt(emptyList()))
    }

    @Test
    fun theContentTypeFollowsTheExtension() {
        assertEquals("application/pdf", documentContentType("a.PDF"))
        assertEquals("application/octet-stream", documentContentType("noextension"))
    }

    @Test
    fun aTranslationGivesOnlyTitlesAndDescriptions() {
        val index = DocumentsIndex(
            folders = listOf(
                DocumentFolder("newsletters", "Newsletters", "From the family", documents = listOf(
                    DocumentEntry("2026-11.pdf", "Newsletter November", "2026-11-15", language = "nl"),
                    DocumentEntry("2026-10.pdf", "Newsletter October", "2026-10-15"),
                )),
                DocumentFolder("graves", "Graves", folders = listOf(DocumentFolder("bach", "Bach"))),
            ),
            documents = listOf(DocumentEntry("about.pdf", "About")),
        )
        val translation = DocumentsIndex(
            folders = listOf(
                DocumentFolder("newsletters", "Nieuwsbrieven", documents = listOf(
                    DocumentEntry("2026-11.pdf", "Nieuwsbrief november", "1900-01-01", "Over de reünie", language = "de"),
                    DocumentEntry("only-here.pdf", "Alleen hier"),
                )),
                DocumentFolder("graves", "", folders = listOf(DocumentFolder("bach", "Bach (graven)"))),
                DocumentFolder("only-here", "Alleen hier"),
            ),
            documents = listOf(DocumentEntry("about.pdf", "Over")),
        )
        val translated = translatedIndex(index, translation)
        val newsletters = translated.folders[0]
        assertEquals("Nieuwsbrieven", newsletters.title)
        assertEquals("From the family", newsletters.description)
        assertEquals(
            listOf(
                DocumentEntry("2026-11.pdf", "Nieuwsbrief november", "2026-11-15", "Over de reünie", language = "nl"),
                DocumentEntry("2026-10.pdf", "Newsletter October", "2026-10-15"),
            ),
            newsletters.documents,
        )
        assertEquals("Graves", translated.folders[1].title)
        assertEquals("Bach (graven)", translated.folders[1].folders.single().title)
        assertEquals(listOf("newsletters", "graves"), translated.folders.map { it.folder })
        assertEquals("Over", translated.documents.single().title)
    }

    @Test
    fun aLanguageIsTwoOrThreeLetters() {
        assertEquals("documents/index-nl.json", documentsIndexKey("nl"))
        assertEquals("documents/index-fry.json", documentsIndexKey("fry"))
        assertNull(documentsIndexKey(""))
        assertNull(documentsIndexKey("NL"))
        assertNull(documentsIndexKey("../x"))
        assertNull(documentsIndexKey("nl-BE"))
    }
}
