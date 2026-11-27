package org.barend.aitona.tree

import kotlin.test.Test
import kotlin.test.assertEquals

class ThumbOffsetTest {
    @Test
    fun theThumbMovesWithTheScroll() {
        assertEquals(0, thumbOffset(100f, 0, 50))
        assertEquals(50, thumbOffset(100f, 25, 50))
        assertEquals(100, thumbOffset(100f, 50, 50))
    }

    @Test
    fun aValueBeyondTheMaximumKeepsTheThumbAtTheEnd() {
        // While resizing, the value can be beyond the new maximum for a moment
        assertEquals(100, thumbOffset(100f, 80, 50))
    }

    @Test
    fun nothingToScrollOrNoRoomIsZero() {
        assertEquals(0, thumbOffset(100f, 0, 0))
        assertEquals(0, thumbOffset(0f, 10, 50))
        assertEquals(0, thumbOffset(Float.NaN, 10, 50))
        assertEquals(0, thumbOffset(Float.POSITIVE_INFINITY, 10, 50))
    }
}
