package org.barend.aitona.person

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import kotlin.test.Test
import kotlin.test.assertEquals

class ImageViewerTest {
    @Test
    fun aWideImageFitsInTheWidth() {
        // 400 x 200 in a space of 800 x 800: 800 x 400, centered vertically
        assertEquals(Rect(0f, 200f, 800f, 600f), fittedRect(800f, 800f, 400, 200))
        assertEquals(Rect(250f, 0f, 550f, 600f), fittedRect(800f, 600f, 100, 200))
    }

    @Test
    fun aClickRelativeToTheImage() {
        val image = Rect(0f, 200f, 800f, 600f)
        assertEquals(0.25 to 0.5, relativePoint(Offset(200f, 400f), image))
        assertEquals(1.0 to 0.0, relativePoint(Offset(800f, 200f), image))
        // Beside the image (the space above it): no point
        assertEquals(null, relativePoint(Offset(200f, 100f), image))
    }

    @Test
    fun numbersFromLeftToRight() {
        val people = listOf(MediaPerson(5, 0.1, 0.5), MediaPerson(2, 0.6, 0.4), MediaPerson(9))
        assertEquals(mapOf(5 to 1, 2 to 2), arrowNumbers(people))
    }

    @Test
    fun megabytesWithOneDecimal() {
        assertEquals("2.4 MB", megabytes(2_500_000))   // 2.38 MiB
        assertEquals("1.0 MB", megabytes(1_048_576))
        assertEquals("0.0 MB", megabytes(10_000))
    }
}
