package org.barend.aitona.account

import org.barend.aitona.foundation.escapeHtml

// The two emails: the invite and the forgotten password. Each is a template in R2 (Templates.kt,
// texts/invite-mail.en.html, texts/reset-mail.nl.html, …): the wording, the subject (its <title>) and
// the layout are all there. The text part of the email is made from the HTML. Every value that comes
// from a user (names, the site's name) is escaped in the HTML.

/**
 * The link of an email: the page in [language], with the token in the fragment, so it never
 * reaches a log.
 */
fun passwordLink(workerUrl: String, page: String, token: String, language: String = DEFAULT_LANGUAGE): String =
    "${workerUrl.trimEnd('/')}/$page?$LANGUAGE_PARAMETER=$language#token=$token"

const val LANGUAGE_PARAMETER = "lang"

const val TEMPLATE_INVITE_MAIL = "invite-mail"
const val TEMPLATE_RESET_MAIL = "reset-mail"

/**
 * The mail of [template] to [to]. [values] are the placeholders: a null one is absent, which the
 * template's {?name} and {!name} blocks see. The language of the mail is that of the template.
 */
private fun mail(template: Template, to: String, values: Map<String, String?>, replyTo: String? = null): Mail {
    val all = values + ("lang" to template.language)
    val html = fillTemplate(template.html, all.mapValues { it.value?.let(::escapeHtml) })
    return Mail(
        to = to,
        subject = templateTitle(template, all),
        html = html,
        text = htmlToText(html),
        replyTo = replyTo,
    )
}

/** [inviterName]: null for the first administrator, who invites themselves. */
fun inviteMail(template: Template, to: String, name: String, inviterName: String?, inviterEmail: String?, siteName: String, link: String): Mail =
    mail(
        template, to,
        mapOf(
            "name" to name,
            "inviter" to inviterName,
            "site" to siteName,
            "days" to (TokenPurpose.INVITE.seconds / (24 * 3600)).toString(),
            "link" to link,
        ),
        replyTo = inviterEmail,
    )

fun resetMail(template: Template, to: String, name: String, siteName: String, link: String): Mail =
    mail(
        template, to,
        mapOf(
            "name" to name,
            "site" to siteName,
            "minutes" to (TokenPurpose.RESET.seconds / 60).toString(),
            "link" to link,
        ),
    )
