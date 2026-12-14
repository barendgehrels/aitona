package org.barend.aitona.account

import org.barend.aitona.foundation.ERROR_CODE_PASSWORD_LINK
import org.barend.aitona.foundation.Env
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class MailAndPagesTest {
    // A few texts as in service/texts/en.json; a missing key shows itself
    private val texts = Texts("en", mapOf(
        "invite.subject" to "Invitation for {site}",
        "invite.greeting" to "Dear {name},",
        "invite.invited_by" to "{inviter} invited you to {site}.",
        "invite.invited" to "You are invited to {site}.",
        "reset.body" to "Valid for {minutes} minutes.",
        "page.invite.title" to "Welcome",
        "page.invite.intro" to "Choose your password for {site}, {email}.",
        "page.password.title" to "New password",
        "page.rules" to "At least {min} characters.",
    ))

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
        assertEquals("Hello John, {other}", fill("Hello {name}, {other}", "name" to "John"))
        assertEquals("missing.key", texts.get("missing.key"))
    }

    @Test
    fun mailsEscapeWhatUsersTyped() {
        val mail = inviteMail(texts, "a@example.com", "<b>John</b>", "Alice & co", "alice@example.com", "Family", "https://x/invite#token=a")
        assertFalse("<b>John</b>" in mail.html)
        assertTrue("&lt;b&gt;John&lt;/b&gt;" in mail.html)
        assertTrue("Alice &amp; co invited you to Family" in mail.html)
        assertTrue("<html lang=\"en\">" in mail.html)
        assertTrue("https://x/invite#token=a" in mail.text)
        assertEquals("alice@example.com", mail.replyTo)
        assertEquals("Invitation for Family", mail.subject)
        // The first administrator has no inviter
        assertTrue("You are invited to Family" in inviteMail(texts, "a@example.com", "A", null, null, "Family", "l").text)
        val reset = resetMail(texts, "a@example.com", "A", "Family", "l")
        assertNull(reset.replyTo)
        assertTrue("Valid for 60 minutes" in reset.text)
    }

    @Test
    fun pageNeverPastesTheSiteNameIntoItsCode() {
        val html = passwordPageHtml(isInvite = true, siteName = "</script><script>alert(1)</script>", studioUrl = "javascript:alert(1)", texts)
        assertFalse("<script>alert(1)" in html)
        assertTrue("\"app\":null" in html)
        assertTrue("\"save\":\"/accept\"" in html)
        assertTrue("\"link\":$ERROR_CODE_PASSWORD_LINK" in html)
        assertTrue("<h1>Welcome</h1>" in html)
        val reset = passwordPageHtml(isInvite = false, siteName = "S", studioUrl = "https://app.example", texts, nonce = "n0nce")
        assertTrue("<script nonce=\"n0nce\">" in reset)   // the only script that runs
        assertTrue("\"endpoint\":\"/password\"" in reset)
        assertTrue("\"save\":\"/set\"" in reset)
        assertTrue("<h1>New password</h1>" in reset)
    }

    @Test
    fun pageTextsOfOnePage() {
        val t = pageTexts(texts, isInvite = true, siteName = "Family")
        assertEquals("Choose your password for Family, {email}.", t["intro"])
        assertEquals("At least $PASSWORD_MIN_LENGTH characters.", t["rules"])
        assertNull(t["password.title"])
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
