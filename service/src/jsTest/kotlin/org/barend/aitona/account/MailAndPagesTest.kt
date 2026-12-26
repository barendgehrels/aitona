package org.barend.aitona.account

import org.barend.aitona.foundation.ERROR_CODE_PASSWORD_LINK
import org.barend.aitona.foundation.Env
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MailAndPagesTest {
    // Templates as in service/texts, cut down
    private val inviteMail = Template("en", """<!DOCTYPE html><html lang="{lang}"><head><title>Invitation for {site}</title></head>""" +
        """<body><p>Dear {name},</p><p>{?inviter}{inviter} invited you to {site}.{/inviter}{!inviter}You are invited to {site}.{/inviter}</p>""" +
        """<p><a href="{link}">Choose your password</a></p><p>Copy this link:<br>{link}</p></body></html>""")
    private val resetMail = Template("en", """<!DOCTYPE html><html lang="{lang}"><head><title>New password for {site}</title></head>""" +
        """<body><p>Dear {name},</p><p>Valid for {minutes} minutes.</p><p><a href="{link}">Choose</a></p></body></html>""")
    private val page = "<title>Welcome – {site}</title><header>{site}</header><h1>Welcome</h1>" +
        "<span data-text=\"dear\">Dear {name}.</span>{script}"

    @Test
    fun linksCarryTheLanguageAndTheTokenInTheFragment() {
        assertEquals("https://x.example/invite?lang=en#token=abc", passwordLink("https://x.example/", PAGE_INVITE, "abc"))
        assertEquals("https://x.example/password?lang=nl#token=abc", passwordLink("https://x.example", PAGE_PASSWORD, "abc", "nl"))
    }

    @Test
    fun languages() {
        assertEquals("nl", languageCode("nl-BE"))
        assertEquals("en", languageCode(" EN "))
        assertNull(languageCode("x"))
        assertNull(languageCode("1a"))
        assertEquals("de", firstAcceptedLanguage("de-DE,de;q=0.9,en;q=0.8"))
        assertNull(firstAcceptedLanguage("*"))
    }

    @Test
    fun templatesFillEachPlaceholderOnce() {
        // A value that contains a placeholder is not filled again; unknown names stay
        assertEquals("a <b> & {unknown} {a}", fillTemplate("{a} {unknown} {b}", mapOf("a" to "a <b> &", "b" to "{a}")))
    }

    @Test
    fun templateBlocksAreKeptOrRemoved() {
        val template = "{?x}X={x}{/x}|{!x}no x{/x}|{?y}Y{/y}"
        assertEquals("X=1||", fillTemplate(template, mapOf("x" to "1")))
        assertEquals("|no x|", fillTemplate(template, mapOf("x" to null)))
        assertEquals("|no x|", fillTemplate(template, mapOf("x" to " ")))
    }

    @Test
    fun textOfHtml() {
        assertEquals("Hi & bye\n\nSee <this>", htmlToText("<!DOCTYPE html><html><head><title>T</title><style>p{}</style></head>" +
            "<body><p>Hi &amp; bye</p><p>See &lt;this&gt;</p></body></html>"))
        assertEquals("a\nb", htmlToText("<p>a<br>b</p>"))
    }

    @Test
    fun mailsEscapeWhatUsersTypedAndKeepTheirText() {
        val mail = inviteMail(inviteMail, "a@example.com", "<b>John</b>", "Alice & co", "alice@example.com", "Family", "https://x/invite#token=a")
        assertFalse("<b>John</b>" in mail.html)
        assertTrue("&lt;b&gt;John&lt;/b&gt;" in mail.html)
        assertTrue("Alice &amp; co invited you to Family" in mail.html)
        assertTrue("<html lang=\"en\">" in mail.html)
        assertTrue("Alice & co invited you to Family" in mail.text)
        assertTrue("https://x/invite#token=a" in mail.text)
        assertEquals("alice@example.com", mail.replyTo)
        assertEquals("Invitation for Family", mail.subject)
        // The first administrator has no inviter: the other sentence, and no reply address
        val first = inviteMail(inviteMail, "a@example.com", "A", null, null, "Family", "l")
        assertTrue("You are invited to Family" in first.text)
        assertFalse("invited you" in first.text)
        assertNull(first.replyTo)
        val reset = resetMail(resetMail, "a@example.com", "A", "Family", "l")
        assertNull(reset.replyTo)
        assertEquals("New password for Family", reset.subject)
        assertTrue("Valid for 60 minutes" in reset.text)
    }

    @Test
    fun pageNeverPastesTheSiteNameIntoItsCode() {
        val html = passwordPageHtml(isInvite = true, siteName = "</script><script>alert(1)</script>", studioUrl = "javascript:alert(1)", "en", page)
        assertFalse("<script>alert(1)" in html)
        assertTrue("\"app\":null" in html)
        assertTrue("\"save\":\"/accept\"" in html)
        assertTrue("\"link\":$ERROR_CODE_PASSWORD_LINK" in html)
        assertTrue("<title>Welcome – &lt;/script&gt;&lt;script&gt;alert(1)&lt;/script&gt;</title>" in html)
        val reset = passwordPageHtml(isInvite = false, siteName = "S", studioUrl = "https://app.example", "en", page, nonce = "n0nce")
        assertTrue("<script nonce=\"n0nce\">" in reset)   // the only script that runs
        assertTrue("\"endpoint\":\"/password\"" in reset)
        assertTrue("\"save\":\"/set\"" in reset)
        assertTrue("<span data-text=\"dear\">Dear {name}.</span>" in reset)   // the script fills it in
        assertFalse("{script}" in reset)
        assertTrue("minlength=\"$PASSWORD_MIN_LENGTH\"" in passwordPageHtml(isInvite = true, siteName = "S", studioUrl = null, "nl", "<input minlength=\"{min}\">"))
    }

    @Test
    fun localMailGoesToTheLogOnlyOnLocalhost() {
        assertTrue(isLocal("http://localhost:8787"))
        assertTrue(isLocal("http://127.0.0.1:8787"))
        assertFalse(isLocal("https://localhost.example.com"))
        assertFalse(isLocal("http://localhost.evil.example"))
    }

    @Test
    fun studioIsTheWorkersUnlessSet() {
        fun env(worker: String?, studio: String?): Env =
            js("{}").unsafeCast<Env>().also { it.asDynamic().WORKER_URL = worker; it.asDynamic().STUDIO_URL = studio }
        assertEquals("https://tree.example/studio/", studioUrl(env("https://tree.example/", null)))
        assertEquals("https://tree.example/studio/", studioUrl(env("https://tree.example", "")))
        assertEquals("https://studio.example/", studioUrl(env("https://tree.example", "https://studio.example/")))
        // Locally, wrangler dev serves no Studio
        assertNull(studioUrl(env("http://localhost:8787", null)))
        assertNull(studioUrl(env(null, null)))
    }
}
