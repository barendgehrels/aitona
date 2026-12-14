package org.barend.aitona.tree

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class TreeTest {
    @Test
    fun aPublicTreeIsKeptForAMinute() {
        assertTrue(isFresh(1_000.0, 1_000.0))
        assertTrue(isFresh(1_000.0, 1_000.0 + PUBLIC_TREE_CACHE_MILLIS - 1))
        assertFalse(isFresh(1_000.0, 1_000.0 + PUBLIC_TREE_CACHE_MILLIS))
        assertFalse(isFresh(1_000.0, 999.0))   // a clock that went back
    }
}
