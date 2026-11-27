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
    fun foldersInTheirOrderDocumentsNewestFirst() {
        val shown = shownIndex(index)
        assertEquals(listOf("newsletters", "graves"), shown.folders.map { it.folder })
        assertEquals(listOf("new.pdf", "old.pdf", "undated.pdf"), shown.folders[0].documents.map { it.file })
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
}
