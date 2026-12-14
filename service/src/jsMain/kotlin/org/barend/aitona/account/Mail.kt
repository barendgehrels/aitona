package org.barend.aitona.account

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import org.barend.aitona.foundation.ENV_MAIL_FROM
import org.barend.aitona.foundation.ENV_RESEND_API_KEY
import org.barend.aitona.foundation.ERROR_CODE_SEND_MAIL
import org.barend.aitona.foundation.Env
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.headersOf
import org.barend.aitona.foundation.requireEnv
import org.barend.aitona.foundation.requireWithinLimit
import org.barend.aitona.foundation.serviceJson
import web.http.BodyInit
import web.http.POST
import web.http.RequestInit
import web.http.RequestMethod
import web.http.fetch
import web.http.text

// Sending an email (docs/ACCOUNTS-PLAN.md, "Emails"): through Resend's HTTP API. Another provider
// is a change here only.

private const val RESEND_URL = "https://api.resend.com/emails"

class Mail(val to: String, val subject: String, val html: String, val text: String, val replyTo: String? = null)

@Serializable
private class ResendEmail(
    val from: String,
    val to: List<String>,
    val subject: String,
    val html: String,
    val text: String,
    @SerialName("reply_to") val replyTo: String? = null,
)

@Serializable
private class ResendError(val name: String = "")

/** Locally (WORKER_URL on localhost) without RESEND_API_KEY, the email goes to the log instead. */
fun isLocal(workerUrl: String): Boolean =
    workerUrl.startsWith("http://localhost:") || workerUrl.startsWith("http://127.0.0.1:")

/** Who can make the service send an email: anyone (a reset), or only an administrator (an invite) */
enum class MailKind { RESET, INVITE }

/**
 * Sends [mail]; a failure is SEND_MAIL. The emails are limited (MAIL_LIMITER) per [kind]: so
 * nobody can use up the Resend quota, and a flood of resets doesn't stop the invites.
 */
suspend fun sendMail(env: Env, workerUrl: String, mail: Mail, kind: MailKind) {
    requireWithinLimit(env.MAIL_LIMITER, "MAIL_LIMITER", "mail:${kind.name.lowercase()}")
    val key = env.RESEND_API_KEY?.takeIf { it.isNotBlank() }
    if (key == null && isLocal(workerUrl)) {
        console.log("Email to ${mail.to}: ${mail.subject}\n${mail.text}")
        return
    }
    val request = ResendEmail(
        from = requireEnv(env.MAIL_FROM, ENV_MAIL_FROM), to = listOf(mail.to), subject = mail.subject,
        html = mail.html, text = mail.text, replyTo = mail.replyTo,
    )
    val authorization = "Bearer ${requireEnv(key, ENV_RESEND_API_KEY)}"
    val response = try {
        fetch(RESEND_URL, RequestInit(
            method = RequestMethod.POST,
            headers = headersOf("Authorization" to authorization, "Content-Type" to "application/json"),
            body = BodyInit(serviceJson.encodeToString(request)),
        )).value
    } catch (e: Throwable) {
        console.error("Resend could not be reached")
        throw ServiceException(ERROR_CODE_SEND_MAIL, "The email could not be sent", 502)
    }
    if (!response.ok) {
        // Only the name of Resend's error (validation_error, …): its message may hold the address
        val name = runCatching { serviceJson.decodeFromString<ResendError>(response.text()).name }.getOrNull()
        console.error("Resend failed with ${response.status}: $name")
        throw ServiceException(ERROR_CODE_SEND_MAIL, "The email could not be sent", 502)
    }
}
