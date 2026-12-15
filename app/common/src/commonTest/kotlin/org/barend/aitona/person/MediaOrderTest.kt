package org.barend.aitona.person

import kotlin.test.Test
import kotlin.test.assertEquals

class MediaOrderTest {
    private fun media(id: Int, title: String?, date: String? = null) = PersonMedia(id, title = title, date = date)

    @Test
    fun datedMediaByDateThenUndatedByTitle() {
        val sorted = listOf(
            media(1, "Wedding", "1 JUN 1950"),
            media(2, "zebra"),
            media(3, "Birth", "1920"),
            media(4, "apple"),
            media(5, "Holiday", "ABT 1935"),
        ).sortedForGallery()
        assertEquals(listOf(3, 5, 1, 4, 2), sorted.map { it.id })
    }

    @Test
    fun blankOrUnparseableDateFallsBackToTitle() {
        val sorted = listOf(media(1, "b", " "), media(2, "A"), media(3, "c")).sortedForGallery()
        assertEquals(listOf(2, 1, 3), sorted.map { it.id })
    }

    @Test
    fun missingTitleUsesFileName() {
        val sorted = listOf(
            PersonMedia(1, title = null, file = "photos/Zoo.jpg"),
            media(2, "Apple"),
        ).sortedForGallery()
        assertEquals(listOf(2, 1), sorted.map { it.id })
    }
}
