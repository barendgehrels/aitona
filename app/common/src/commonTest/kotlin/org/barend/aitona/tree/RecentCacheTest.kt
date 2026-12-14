package org.barend.aitona.tree

import kotlin.test.Test
import kotlin.test.assertEquals

class RecentCacheTest {
    @Test
    fun theOldestGoFirstButTheKeptOnesStay() {
        val cache = mapOf("a" to 1, "b" to 2, "c" to 3)
        assertEquals(listOf("b", "c", "d"), cache.withRecent("d", 4, max = 3).keys.toList())
        // Again the most recent
        assertEquals(listOf("b", "c", "a"), cache.withRecent("a", 5, max = 3).keys.toList())
        // Those on screen stay, whatever their number: an image still shown is never dropped
        assertEquals(listOf("a", "b", "d"), cache.withRecent("d", 4, max = 1, keep = setOf("a", "b")).keys.toList())
        assertEquals(listOf("a", "b", "d"), cache.withRecent("d", 4, max = 0, keep = setOf("a", "b", "d")).keys.toList())
    }
}
