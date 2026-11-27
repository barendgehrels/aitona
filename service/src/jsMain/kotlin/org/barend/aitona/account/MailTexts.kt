package org.barend.aitona.account

import org.barend.aitona.foundation.escapeHtml

// The texts of the two emails, in Dutch: the invite and the forgotten password. Every value that
// comes from a user (names, the site's name) is escaped in the HTML.

/** The link of an email: the page, with the token in the fragment, so it never reaches a log. */
fun passwordLink(publicUrl: String, page: String, token: String): String = "${publicUrl.trimEnd('/')}/$page#token=$token"

private fun html(paragraphs: List<String>, link: String, button: String): String {
    val body = paragraphs.joinToString("\n") { "<p>${escapeHtml(it)}</p>" }
    return """<!DOCTYPE html>
<html lang="nl"><body style="font-family: sans-serif; line-height: 1.5; max-width: 36em">
$body
<p><a href="${escapeHtml(link)}" style="display: inline-block; padding: 0.6em 1.2em; background: #2f5d50; color: #ffffff; text-decoration: none; border-radius: 4px">${escapeHtml(button)}</a></p>
<p style="color: #666666; font-size: 0.9em">Werkt de knop niet? Kopieer dan deze link naar je browser:<br>${escapeHtml(link)}</p>
</body></html>"""
}

private fun text(paragraphs: List<String>, link: String): String =
    (paragraphs + link).joinToString("\n\n")

/** [inviterName]: null for the first administrator, invited with the IMPORT_TOKEN. */
fun inviteMail(to: String, name: String, inviterName: String?, inviterEmail: String?, siteName: String, link: String): Mail {
    val days = TokenPurpose.INVITE.seconds / (24 * 3600)
    val paragraphs = listOf(
        "Beste $name,",
        if (inviterName != null) "$inviterName heeft je uitgenodigd voor $siteName." else "Je bent uitgenodigd voor $siteName.",
        "Kies via de link hieronder je wachtwoord. Daarna log je in met dit e-mailadres en dat wachtwoord. " +
            "De link is $days dagen geldig en werkt één keer.",
    )
    return Mail(
        to = to,
        subject = "Uitnodiging voor $siteName",
        html = html(paragraphs, link, "Kies je wachtwoord"),
        text = text(paragraphs, link),
        replyTo = inviterEmail,
    )
}

fun resetMail(to: String, name: String, siteName: String, link: String): Mail {
    val paragraphs = listOf(
        "Beste $name,",
        "Je hebt gevraagd om een nieuw wachtwoord voor $siteName. Kies het via de link hieronder. " +
            "De link is ${TokenPurpose.RESET.seconds / 60} minuten geldig en werkt één keer.",
        "Heb je dit niet gevraagd? Dan kun je deze e-mail negeren: je wachtwoord blijft zoals het was.",
    )
    return Mail(
        to = to,
        subject = "Nieuw wachtwoord voor $siteName",
        html = html(paragraphs, link, "Kies een nieuw wachtwoord"),
        text = text(paragraphs, link),
    )
}
