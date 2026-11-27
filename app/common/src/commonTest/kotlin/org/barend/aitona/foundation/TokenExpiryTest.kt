package org.barend.aitona.foundation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class TokenExpiryTest {
    @Test
    fun expiryIsReadFromThePayload() {
        assertEquals(1_800_000_000L, tokenExpiry(testToken(1_800_000_000L)))
        assertNull(tokenExpiry("not a token"))
    }

    @Test
    fun refreshedWithinTheMargin() {
        val now = 1_800_000_000L
        assertTrue(tokenExpiresSoon(testToken(now + REFRESH_MARGIN_SECONDS), now))
        assertFalse(tokenExpiresSoon(testToken(now + REFRESH_MARGIN_SECONDS + 1), now))
        assertFalse(tokenExpiresSoon("unreadable", now))   // the service decides
    }
}
