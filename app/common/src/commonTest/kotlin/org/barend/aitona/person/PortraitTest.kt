package org.barend.aitona.person

import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class PortraitTest {
    private fun near(expected: Double, actual: Double) = assertTrue(abs(expected - actual) < 1e-9, "$expected != $actual")

    /** The shape in pixels: 3 wide by 4 high */
    private fun assertPortraitShape(crop: Crop, width: Int, height: Int) = near(PORTRAIT_ASPECT, crop.w * width / (crop.h * height))

    @Test
    fun withoutAnArrowTheLargestInTheMiddle() {
        // A landscape image: the full height
        val wide = firstPortraitCrop(1000, 800, null)
        assertPortraitShape(wide, 1000, 800)
        near(1.0, wide.h)
        near(0.5, wide.x + wide.w / 2)
        // A narrow image: the full width
        val narrow = firstPortraitCrop(300, 1000, null)
        near(1.0, narrow.w)
        near(0.5, narrow.y + narrow.h / 2)
        assertTrue(narrow.isValid)
    }

    @Test
    fun aroundTheArrowWithRoomAbove() {
        val crop = firstPortraitCrop(1000, 800, 0.5 to 0.5)
        assertPortraitShape(crop, 1000, 800)
        near(0.45, crop.h)
        near(0.5, crop.x + crop.w / 2)
        near(0.5, crop.y + crop.h * 0.4)
        // Near an edge: within the image
        val corner = firstPortraitCrop(1000, 800, 0.02 to 0.98)
        assertEquals(0.0, corner.x)
        near(1.0, corner.y + corner.h)
        assertTrue(corner.isValid)
    }

    @Test
    fun movedStaysWithinTheImage() {
        val crop = Crop(0.1, 0.1, 0.3, 0.4)
        assertEquals(Crop(0.2, 0.1, 0.3, 0.4), crop.moved(0.1, 0.0).let { it.copy(x = kotlin.math.round(it.x * 10) / 10) })
        assertEquals(Crop(0.7, 0.0, 0.3, 0.4), crop.moved(5.0, -5.0))
    }

    @Test
    fun resizedKeepsItsShape() {
        val crop = firstPortraitCrop(1000, 800, 0.5 to 0.5)
        val larger = crop.resized(0.1, 1000, 800)
        assertPortraitShape(larger, 1000, 800)
        near(crop.h + 0.1, larger.h)
        assertEquals(crop.x to crop.y, larger.x to larger.y)
        // Not past the image, not to nothing
        assertTrue(crop.resized(5.0, 1000, 800).isValid)
        assertTrue(crop.resized(-5.0, 1000, 800).h > 0.0)
    }

    @Test
    fun theSourceHasTheShapeOfTheBox() {
        // A 3:4 crop in a 3:4 box: as it is
        val source = portraitSource(1000, 800, Crop(0.1, 0.1, 0.3, 0.5), 0.75)
        near(100.0, source.left.toDouble())
        near(80.0, source.top.toDouble())
        near(300.0, source.width.toDouble())
        near(400.0, source.height.toDouble())
        // The whole landscape image in a 3:4 box: its middle
        val whole = portraitSource(1000, 800, null, 0.75)
        near(600.0, whole.width.toDouble())
        near(200.0, whole.left.toDouble())
        near(800.0, whole.height.toDouble())
    }

    @Test
    fun theTreeGetsThePortraitWithADisplayCopy() {
        val sha = "a".repeat(64)
        val crop = Crop(0.1, 0.1, 0.3, 0.4)
        val person = PersonResponse(
            1,
            media = listOf(
                PersonMedia(1, sha256 = sha, display = true),
                PersonMedia(2, sha256 = sha, display = true, portrait = true, crop = crop),
            ),
        )
        assertEquals(org.barend.aitona.tree.TreePortrait(sha, crop), portraitOf(person))
        assertEquals(null, portraitOf(PersonResponse(1, media = listOf(PersonMedia(2, sha256 = sha, portrait = true)))))
    }
}
