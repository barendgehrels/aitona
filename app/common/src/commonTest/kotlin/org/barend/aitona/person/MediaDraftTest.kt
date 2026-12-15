package org.barend.aitona.person

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MediaDraftTest {
    @Test
    fun newFile() {
        val draft = MediaDraft.new(1, "brief_1923.pdf", 2_500_000)
        assertTrue(draft.isNew)
        assertTrue(draft.isChanged)
        assertFalse(draft.isImage)
        assertEquals("brief 1923", draft.title)
        assertNull(draft.problem)
        assertNotNull(draft.copy(byteCount = MAX_MEDIA_BYTES + 1).problem)
        assertEquals("2.3 MB", byteSize(2_500_000))
        assertEquals("640 KB", byteSize(655_360))
    }

    @Test
    fun storedFile() {
        val draft = MediaDraft.of(1, PersonMedia(50, title = "Wedding", file = "C:\\Photos\\wedding.JPG", shared = true))
        assertEquals("wedding.JPG", draft.name)
        assertTrue(draft.isImage)
        assertTrue(draft.shared)
        assertFalse(draft.isChanged)
        assertFalse(draft.copy(title = "Wedding ").isChanged)
        assertTrue(draft.copy(title = "").isChanged)
    }

    @Test
    fun dateOfTheImage() {
        val stored = MediaDraft.of(1, PersonMedia(50, title = "Wedding", file = "wedding.jpg", date = "15 MAY 1995"))
        assertEquals("15 MAY 1995", stored.date)
        assertFalse(stored.isChanged)
        assertTrue(stored.copy(date = "").isChanged)
        assertEquals(null, stored.copy(date = "").dateOrNull)
        assertTrue(stored.copy(date = "soon").let { it.isChanged && !it.isDateValid })
        // Typed as 15-05-1995, it is the same date as stored
        assertFalse(stored.copy(date = "15-05-1995").isChanged)
        assertEquals("15 MAY 1995", stored.copy(date = "15-05-1995").dateOrNull)
    }
}
