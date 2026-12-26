package org.barend.aitona.account

import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.afterResponse
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.foundation.requireWithinIpLimit
import web.http.Response

/**
 * POST /password_reset: the email with a link to choose a new password, only for an active user,
 * and at most once per RESET_INTERVAL_SECONDS. The answer is always the same and comes at once:
 * the work goes on after it (waitUntil), so neither the answer nor its time tells who is invited.
 */
suspend fun handlePasswordReset(call: Call): Response {
    requireWithinIpLimit(call, call.env.ACCOUNT_LIMITER, "ACCOUNT_LIMITER")
    val body = call.decodeBody<PasswordResetRequest>()
    val email = normalizedEmail(body.email)
    if (isEmailValid(email)) {
        call.afterResponse("Reset email") { sendResetMail(call, email) }
    }
    return jsonResponse(EmptyResponse())
}

private suspend fun sendResetMail(call: Call, email: String) {
    val db = requireDb(call.env)
    val user = findUserByEmail(db, email)
    if (user == null) {
        console.warn("Reset email not sent: no user with that address")
        return
    }
    if (user.status != USER_STATUS_ACTIVE) {
        console.warn("Reset email for user ${user.id} not sent: the user is ${user.status}, not $USER_STATUS_ACTIVE")
        return
    }
    sendResetMail(call, user)
}

/** The reset email to active [user], unless one was sent within RESET_INTERVAL_SECONDS */
internal suspend fun sendResetMail(call: Call, user: User) {
    val db = requireDb(call.env)
    val token = createPasswordToken(db, user.id, TokenPurpose.RESET, notWithinSeconds = RESET_INTERVAL_SECONDS)
    if (token == null) {
        console.warn("Reset email for user ${user.id} not sent: one was sent less than ${RESET_INTERVAL_SECONDS / 60} minutes ago")
        return
    }
    val workerUrl = workerUrl(call.env)
    val template = loadTemplate(call.env, TEMPLATE_RESET_MAIL, user.language)
    sendMail(call.env, workerUrl, resetMail(template, user.email, user.name, siteName(call.env), passwordLink(workerUrl, PAGE_PASSWORD, token, template.language)), MailKind.RESET)
    console.log("Reset email sent for user ${user.id}")
}
