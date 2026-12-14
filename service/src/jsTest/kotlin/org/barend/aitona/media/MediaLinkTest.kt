package org.barend.aitona.media

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise
import org.barend.aitona.authentication.hmacSha256
import org.barend.aitona.person.MEDIA_DISPLAY
import org.barend.aitona.person.MEDIA_LINK_SECONDS
import org.barend.aitona.person.MEDIA_ORIGINAL
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

@OptIn(DelicateCoroutinesApi::class)
class MediaLinkTest {
    private val now = 1_800_000_000L
    private val sha = "a".repeat(64)

    @Test
    fun linkIsValidUntilItsTime() {
        assertNull(mediaLinkTimeProblem(now + MEDIA_LINK_SECONDS, now))
        assertEquals("expired", mediaLinkTimeProblem(now, now))
        assertEquals("no time", mediaLinkTimeProblem(null, now))
        assertEquals("too far ahead", mediaLinkTimeProblem(now + 24 * 3600, now))
    }

    @Test
    fun hmacMatchesRfc4231() = GlobalScope.promise {
        val mac = hmacSha256("Jefe".encodeToByteArray(), "what do ya want for nothing?".encodeToByteArray())
        val hex = mac.joinToString("") { (it.toInt() and 0xff).toString(16).padStart(2, '0') }
        assertEquals("5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843", hex)
    }

    @Test
    fun signatureCoversFileTimeAndSecret() = GlobalScope.promise {
        val signature = mediaLinkSignature("secret", sha, now)
        assertEquals(signature, mediaLinkSignature("secret", sha, now))
        assertNotEquals(signature, mediaLinkSignature("secret", sha, now + 1))
        assertNotEquals(signature, mediaLinkSignature("secret", "b".repeat(64), now))
        assertNotEquals(signature, mediaLinkSignature("other", sha, now))
    }

    @Test
    fun privateFilesStayBrieflyInTheBrowser() {
        assertEquals("public, max-age=31536000, immutable", mediaCacheControl(true, MEDIA_ORIGINAL))
        assertEquals("private, max-age=$DISPLAY_CACHE_SECONDS", mediaCacheControl(false, MEDIA_DISPLAY))
        assertEquals("private, max-age=$MEDIA_LINK_SECONDS", mediaCacheControl(false, MEDIA_ORIGINAL))
    }
}
