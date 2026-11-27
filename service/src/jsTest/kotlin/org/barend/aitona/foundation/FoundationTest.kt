package org.barend.aitona.foundation

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class FoundationTest {
    @Test
    fun bearerTokenFromHeader() {
        assertEquals("abc", bearerToken("Bearer abc"))
        assertEquals("abc", bearerToken("bearer  abc "))
        assertNull(bearerToken("Basic abc"))
        assertNull(bearerToken(null))
    }

    @Test
    fun tokenMustMatchExactly() {
        assertTrue(tokenMatches("secret", "secret"))
        assertFalse(tokenMatches("secreT", "secret"))
        assertFalse(tokenMatches("secret2", "secret"))
        assertFalse(tokenMatches(null, "secret"))
    }

    @Test
    fun corsOnlyForOurOrigins() {
        assertEquals(LOCAL_WEB_ORIGIN, corsOrigin(LOCAL_WEB_ORIGIN, null))
        assertEquals("https://a.example", corsOrigin("https://a.example/", "https://b.example, https://a.example"))
        assertNull(corsOrigin("https://evil.example", "https://a.example"))
        assertNull(corsOrigin(null, "https://a.example"))
    }
}
