package org.barend.aitona.account

import org.barend.aitona.foundation.ERROR_CODE_PASSWORD_LINK
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MailAndPagesTest {
    @Test
    fun linksCarryTheTokenInTheFragment() {
        assertEquals("https://x.example/invite#token=abc", passwordLink("https://x.example/", PAGE_INVITE, "abc"))
        assertEquals("https://x.example/password#token=abc", passwordLink("https://x.example", PAGE_PASSWORD, "abc"))
    }

    @Test
    fun mailsEscapeWhatUsersTyped() {
        val mail = inviteMail("a@b.nl", "<b>John</b>", "Alice & co", "alice@example.com", "Stamboom", "https://x/invite#token=a")
        assertFalse("<b>John</b>" in mail.html)
        assertTrue("&lt;b&gt;John&lt;/b&gt;" in mail.html)
        assertTrue("Alice &amp; co heeft je uitgenodigd" in mail.html)
        assertTrue("https://x/invite#token=a" in mail.text)
        assertEquals("alice@example.com", mail.replyTo)
        assertEquals("Uitnodiging voor Stamboom", mail.subject)
        // The first administrator has no inviter
        assertTrue("Je bent uitgenodigd voor Stamboom" in inviteMail("a@b.nl", "A", null, null, "Stamboom", "l").text)
        val reset = resetMail("a@b.nl", "A", "Stamboom", "l")
        assertNull(reset.replyTo)
        assertTrue("60 minuten geldig" in reset.text)
    }

    @Test
    fun pageNeverPastesTheSiteNameIntoItsCode() {
        val html = passwordPageHtml(isInvite = true, siteName = "</script><script>alert(1)</script>", appUrl = "javascript:alert(1)")
        assertFalse("<script>alert(1)" in html)
        assertTrue("\"app\":null" in html)
        assertTrue("\"save\":\"/accept\"" in html)
        assertTrue("\"link\":$ERROR_CODE_PASSWORD_LINK" in html)
        val reset = passwordPageHtml(isInvite = false, siteName = "S", appUrl = "https://app.example")
        assertTrue("\"endpoint\":\"/password\"" in reset)
        assertTrue("\"save\":\"/set\"" in reset)
    }

    @Test
    fun localMailGoesToTheLogOnlyOnLocalhost() {
        assertTrue(isLocal("http://localhost:8787"))
        assertTrue(isLocal("http://127.0.0.1:8787"))
        assertFalse(isLocal("https://localhost.example.com"))
        assertFalse(isLocal("http://localhost.evil.example"))
    }
}
