package org.barend.aitona.foundation

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(DelicateCoroutinesApi::class)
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
        // The local web app only while the worker runs locally too
        assertEquals(LOCAL_WEB_ORIGIN, corsOrigin(LOCAL_WEB_ORIGIN, null, "http://localhost:8787"))
        assertNull(corsOrigin(LOCAL_WEB_ORIGIN, null, "https://w.example"))
        assertNull(corsOrigin(LOCAL_WEB_ORIGIN, null))
        assertEquals("https://a.example", corsOrigin("https://a.example/", "https://b.example, https://a.example"))
        assertNull(corsOrigin("https://evil.example", "https://a.example"))
        assertNull(corsOrigin(null, "https://a.example"))
        // The web apps the worker serves itself
        assertEquals("https://w.example", corsOrigin("https://w.example", "", "https://w.example"))
        assertNull(corsOrigin("https://evil.example", "", "https://w.example"))
    }

    @Test
    fun ipv6LimitsPerSubscriberPrefix() {
        assertEquals("203.0.113.7", ipLimitKey("203.0.113.7"))
        assertEquals("203.0.113.7", ipLimitKey("::ffff:203.0.113.7"))
        assertEquals("2001:db8:1:2::/64", ipLimitKey("2001:0db8:0001:0002:aaaa:bbbb:cccc:dddd"))
        assertEquals("2001:db8:1:2::/64", ipLimitKey("2001:db8:1:2::9"))
        assertEquals("2001:db8:0:0::/64", ipLimitKey("2001:db8::1"))
        assertEquals("2001:DB8:1:2::/64".lowercase(), ipLimitKey("2001:DB8:1:2:3:4:5:6"))
    }

    @Test
    fun filesAreNeverRunAsPages() {
        val svg = fileResponse("<svg/>".unsafeCast<web.http.BodyInit>(), "image/svg+xml", "a.svg", "private, max-age=60")
        assertEquals("application/octet-stream", svg.headers.get("Content-Type"))
        assertTrue(svg.headers.get("Content-Disposition")!!.startsWith("attachment"))
        assertEquals("nosniff", svg.headers.get("X-Content-Type-Options"))
        assertTrue(svg.headers.get("Content-Security-Policy")!!.endsWith("sandbox"))
        assertEquals("private, max-age=60", svg.headers.get("Cache-Control"))

        val jpeg = fileResponse("x".unsafeCast<web.http.BodyInit>(), "image/jpeg", "a.jpg", "private, max-age=60")
        assertEquals("image/jpeg", jpeg.headers.get("Content-Type"))
        assertTrue(jpeg.headers.get("Content-Disposition")!!.startsWith("inline"))
        assertTrue(jpeg.headers.get("Content-Security-Policy")!!.endsWith("sandbox"))

        // A PDF viewer doesn't work in a sandbox; nosniff all the same
        val pdf = fileResponse("x".unsafeCast<web.http.BodyInit>(), "application/pdf", "a.pdf", "private, max-age=60")
        assertNull(pdf.headers.get("Content-Security-Policy"))
        assertEquals("nosniff", pdf.headers.get("X-Content-Type-Options"))
    }

    /** A POST whose body is a stream of [chunks] bytes each: sent chunked, without Content-Length */
    private fun chunkedRequest(chunks: Int, size: Int): web.http.Request = js(
        """
        (function (chunks, size) {
          var sent = 0;
          var body = new ReadableStream({
            pull: function (controller) {
              if (sent++ < chunks) controller.enqueue(new Uint8Array(size).fill(97)); else controller.close();
            }
          });
          return new Request('https://service.example.com/x', { method: 'POST', body: body, duplex: 'half' });
        })
        """
    )(chunks, size).unsafeCast<web.http.Request>()

    @Test
    fun aBodyWithoutLengthIsCappedWhileItIsRead() = GlobalScope.promise {
        val small = readBodyText(chunkedRequest(2, 3), max = 10) { throw IllegalStateException("too large") }
        assertEquals("aaaaaa", small)
        val e = assertFailsWith<IllegalStateException> { readBody(chunkedRequest(1000, 1000), max = 10_000) { throw IllegalStateException("too large") } }
        assertEquals("too large", e.message)
    }
}
