package org.barend.aitona.authentication

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertTrue

@OptIn(DelicateCoroutinesApi::class)
class AccessTokenTest {
    private val now = 1_800_000_000L
    private val secret = "current-secret-of-at-least-32-bytes!!"
    private val previous = "previous-secret-of-at-least-32-bytes!"

    private fun part(json: String) = base64Url.encode(json.encodeToByteArray())

    private suspend fun reason(token: String, secrets: List<String> = listOf(secret), at: Long = now) =
        (verifyAccessToken(token, secrets, at) as? AccessTokenCheck.Invalid)?.reason

    @Test
    fun signedTokenIsValidForAnHour() = GlobalScope.promise {
        val token = signAccessToken(secret, 7, now)
        assertEquals(AccessTokenCheck.Valid(7, now), verifyAccessToken(token, listOf(secret), now))
        assertEquals(AccessTokenCheck.Valid(7, now), verifyAccessToken(token, listOf(secret), now + ACCESS_TOKEN_SECONDS - 1))
        assertEquals("expired", reason(token, at = now + ACCESS_TOKEN_SECONDS))
    }

    @Test
    fun previousSecretStaysValidWhileRotating() = GlobalScope.promise {
        val old = signAccessToken(previous, 7, now)
        assertEquals(AccessTokenCheck.Valid(7, now), verifyAccessToken(old, listOf(secret, previous), now))
        assertEquals("unknown kid", reason(old))
        assertNotEquals(keyId(secret), keyId(previous))
    }

    @Test
    fun changedPayloadBreaksTheSignature() = GlobalScope.promise {
        val parts = signAccessToken(secret, 7, now).split('.')
        val forged = part("""{"iss":"aitona","sub":"1","iat":$now,"exp":${now + 3600}}""")
        assertEquals("bad signature", reason("${parts[0]}.$forged.${parts[2]}"))
    }

    @Test
    fun otherAlgorithmsAreRefused() = GlobalScope.promise {
        val payload = part("""{"iss":"aitona","sub":"1","iat":$now,"exp":${now + 3600}}""")
        assertEquals("alg is not HS256", reason("${part("""{"alg":"none","kid":"${keyId(secret)}"}""")}.$payload.AAAA"))
        assertEquals("alg is not HS256", reason("${part("""{"alg":"RS256","kid":"${keyId(secret)}"}""")}.$payload.AAAA"))
    }

    @Test
    fun garbageIsRefused() = GlobalScope.promise {
        assertEquals("not a JWT", reason("abc"))
        assertEquals("not a JWT", reason("a.b.c"))
        assertEquals("not a JWT", reason("a..c"))
        assertEquals("too long", reason("a".repeat(ACCESS_TOKEN_MAX_LENGTH + 1)))
    }

    @Test
    fun claimsAreChecked() = GlobalScope.promise {
        suspend fun signed(payload: String): String {
            val header = part("""{"alg":"HS256","typ":"JWT","kid":"${keyId(secret)}"}""")
            val body = part(payload)
            return "$header.$body.${base64Url.encode(hmacSha256(secret.encodeToByteArray(), "$header.$body".encodeToByteArray()))}"
        }
        assertEquals("wrong iss", reason(signed("""{"iss":"other","sub":"1","iat":$now,"exp":${now + 60}}""")))
        assertEquals("invalid sub", reason(signed("""{"iss":"aitona","sub":"x","iat":$now,"exp":${now + 60}}""")))
        assertEquals("invalid sub", reason(signed("""{"iss":"aitona","sub":"0","iat":$now,"exp":${now + 60}}""")))
        assertEquals("issued in the future", reason(signed("""{"iss":"aitona","sub":"1","iat":${now + 600},"exp":${now + 900}}""")))
        assertEquals("valid too long", reason(signed("""{"iss":"aitona","sub":"1","iat":$now,"exp":${now + ACCESS_TOKEN_SECONDS + 1}}""")))
    }

    @Test
    fun randomTokensAreLongAndDifferent() = GlobalScope.promise {
        val a = randomToken()
        assertEquals(43, a.length)
        assertNotEquals(a, randomToken())
        assertEquals(tokenHash(a), tokenHash(a))
        assertTrue(tokenHash(a) != a)
    }

    @Test
    fun oneChangedSignatureByteIsRefused() = GlobalScope.promise {
        val parts = signAccessToken(secret, 7, now).split('.')
        val signature = base64Url.decode(parts[2])
        signature[0] = (signature[0].toInt() xor 1).toByte()
        assertEquals("bad signature", reason("${parts[0]}.${parts[1]}.${base64Url.encode(signature)}"))
    }

    @Test
    fun currentKidWithThePreviousSecretsSignatureIsRefused() = GlobalScope.promise {
        // The kid picks the secret: a signature of the other one never passes
        val parts = signAccessToken(previous, 7, now).split('.')
        val header = part("""{"alg":"HS256","typ":"JWT","kid":"${keyId(secret)}"}""")
        assertEquals("bad signature", reason("$header.${parts[1]}.${parts[2]}", listOf(secret, previous)))
    }

    @Test
    fun clockSkewOfAMinuteIsTolerated() = GlobalScope.promise {
        assertEquals(AccessTokenCheck.Valid(7, now + 60), verifyAccessToken(signAccessToken(secret, 7, now + 60), listOf(secret), now))
        assertEquals("issued in the future", reason(signAccessToken(secret, 7, now + 61)))
    }
}
