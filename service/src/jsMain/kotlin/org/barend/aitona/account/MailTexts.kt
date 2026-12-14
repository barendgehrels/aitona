package org.barend.aitona.account

import org.barend.aitona.foundation.escapeHtml

// The two emails: the invite and the forgotten password, with the texts of R2 (Texts.kt). Every
// value that comes from a user (names, the site's name) is escaped in the HTML.

/**
 * The link of an email: the page in [language], with the token in the fragment, so it never
 * reaches a log.
 */
fun passwordLink(workerUrl: String, page: String, token: String, language: String = DEFAULT_LANGUAGE): String =
    "${workerUrl.trimEnd('/')}/$page?$LANGUAGE_PARAMETER=$language#token=$token"

const val LANGUAGE_PARAMETER = "lang"

private fun html(language: String, paragraphs: List<String>, link: String, button: String, linkHelp: String): String {
    val body = paragraphs.joinToString("\n") { "<p>${escapeHtml(it)}</p>" }
    return """<!DOCTYPE html>
<html lang="${escapeHtml(language)}"><body style="font-family: sans-serif; line-height: 1.5; max-width: 36em">
$body
<p><a href="${escapeHtml(link)}" style="display: inline-block; padding: 0.6em 1.2em; background: #2f5d50; color: #ffffff; text-decoration: none; border-radius: 4px">${escapeHtml(button)}</a></p>
<p style="color: #666666; font-size: 0.9em">${escapeHtml(linkHelp)}<br>${escapeHtml(link)}</p>
</body></html>"""
}

private fun text(paragraphs: List<String>, link: String): String =
    (paragraphs + link).joinToString("\n\n")

/** [inviterName]: null for the first administrator, who invites themselves. */
fun inviteMail(texts: Texts, to: String, name: String, inviterName: String?, inviterEmail: String?, siteName: String, link: String): Mail {
    val days = TokenPurpose.INVITE.seconds / (24 * 3600)
    val site = "site" to siteName
    val paragraphs = listOf(
        texts.get("invite.greeting", "name" to name),
        if (inviterName != null) texts.get("invite.invited_by", "inviter" to inviterName, site) else texts.get("invite.invited", site),
        texts.get("invite.body", "days" to days, site),
    )
    return Mail(
        to = to,
        subject = texts.get("invite.subject", site),
        html = html(texts.language, paragraphs, link, texts.get("invite.button"), texts.get("mail.link_help")),
        text = text(paragraphs, link),
        replyTo = inviterEmail,
    )
}

fun resetMail(texts: Texts, to: String, name: String, siteName: String, link: String): Mail {
    val site = "site" to siteName
    val paragraphs = listOf(
        texts.get("reset.greeting", "name" to name),
        texts.get("reset.body", "minutes" to TokenPurpose.RESET.seconds / 60, site),
        texts.get("reset.ignore", site),
    )
    return Mail(
        to = to,
        subject = texts.get("reset.subject", site),
        html = html(texts.language, paragraphs, link, texts.get("reset.button"), texts.get("mail.link_help")),
        text = text(paragraphs, link),
    )
}
