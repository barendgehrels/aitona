package org.barend.aitona.authentication

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(DelicateCoroutinesApi::class)
class PasswordsTest {
    private val iterations = PASSWORD_ITERATIONS_MIN

    @Test
    fun rightPasswordMatchesWrongOneNot() = GlobalScope.promise {
        val stored = hashPassword("grandpa came from Dover", iterations)
        assertTrue(checkPassword("grandpa came from Dover", stored, iterations).matches)
        assertFalse(checkPassword("grandpa came from dover", stored, iterations).matches)
        assertFalse(checkPassword("", stored, iterations).matches)
    }

    @Test
    fun saltMakesEveryHashDifferent() = GlobalScope.promise {
        assertNotEquals(hashPassword("hetzelfde wachtwoord", iterations), hashPassword("hetzelfde wachtwoord", iterations))
    }

    @Test
    fun storedHashNamesItsSettings() = GlobalScope.promise {
        val parsed = assertNotNull(parseStoredHash(hashPassword("een wachtwoord", iterations)))
        assertEquals(iterations, parsed.iterations)
        assertEquals(16, parsed.salt.size)
        assertEquals(32, parsed.hash.size)
    }

    @Test
    fun otherIterationsStillMatchAndAskForARehash() = GlobalScope.promise {
        val stored = hashPassword("een wachtwoord", iterations)
        val check = checkPassword("een wachtwoord", stored, iterations * 2)
        assertTrue(check.matches)
        assertTrue(check.needsRehash)
        assertFalse(checkPassword("een wachtwoord", stored, iterations).needsRehash)
        // A wrong password never asks for a rehash
        assertFalse(checkPassword("fout", stored, iterations * 2).needsRehash)
    }

    @Test
    fun noOrForeignHashNeverMatches() = GlobalScope.promise {
        assertFalse(checkPassword("x", null, iterations).matches)
        assertFalse(checkPassword("x", "plain-text", iterations).matches)
        assertNull(parseStoredHash("bcrypt$10000\$AAAA\$AAAA"))
        assertNull(parseStoredHash("pbkdf2-sha256$999999999\$AAAA\$AAAA"))
        assertNull(parseStoredHash("pbkdf2-sha256$10000$!!$!!"))
        // Too few iterations, or an empty hash (which would match anything): not ours
        assertNull(parseStoredHash("pbkdf2-sha256$1\$AAAAAAAAAAAAAAAAAAAAAA\$AAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAAA"))
        assertNull(parseStoredHash("pbkdf2-sha256$10000\$AAAAAAAAAAAAAAAAAAAAAA$"))
    }

    @Test
    fun iterationsVarStaysWithinBounds() {
        assertEquals(PASSWORD_ITERATIONS_MAX, passwordIterations(null))
        assertEquals(PASSWORD_ITERATIONS_MAX, passwordIterations("abc"))
        assertEquals(PASSWORD_ITERATIONS_MAX, passwordIterations("500000"))
        assertEquals(PASSWORD_ITERATIONS_MIN, passwordIterations("10"))
        assertEquals(50_000, passwordIterations(" 50000 "))
    }

    @Test
    fun pbkdf2MatchesAKnownVector() = GlobalScope.promise {
        // RFC 7914, section 11: PBKDF2-HMAC-SHA256, P = "passwd", S = "salt", c = 1, dkLen = 64
        val hex = pbkdf2Sha256("passwd", "salt".encodeToByteArray(), 1, 64)
            .joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        assertEquals(
            "55ac046e56e3089fec1691c22544b605f94185216dde0465e68b9d57c20dacbc" +
                "49ca9cccf179b645991664b39d77ef317c71b845b1e30bd509112041d3a19783",
            hex,
        )
    }

    @Test
    fun constantTimeEqualsComparesWholeArrays() {
        assertTrue(constantTimeEquals(byteArrayOf(1, 2, 3), byteArrayOf(1, 2, 3)))
        assertFalse(constantTimeEquals(byteArrayOf(1, 2, 3), byteArrayOf(1, 2, 4)))
        assertFalse(constantTimeEquals(byteArrayOf(1, 2), byteArrayOf(1, 2, 3)))
    }
}
