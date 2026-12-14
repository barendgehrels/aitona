package org.barend.aitona.account

import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_INVITE
import org.barend.aitona.foundation.ERROR_CODE_PERMISSION
import org.barend.aitona.foundation.Env
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.foundation.requireWithinLimit
import web.http.Response

// The first administrator. While there is no active administrator (a new tree, or every one
// blocked), the login screen offers to send the invite to the address of the FIRST_ADMIN_EMAIL
// var. Never to an address a visitor typed: whoever opens a new tree first can at most send a
// mail to the administrator's own inbox, which ACCOUNT_LIMITER limits.

/** The FIRST_ADMIN_EMAIL var, normalized; null when not set or not an address */
fun firstAdminEmail(env: Env): String? = env.FIRST_ADMIN_EMAIL?.let { normalizedEmail(it) }?.takeIf { isEmailValid(it) }

/**
 * The user at FIRST_ADMIN_EMAIL as administrator: an invited or active one keeps their status; a
 * blocked one is invited again, so that only who reads that mailbox gets in (anyone can ask for
 * this, and the old password may be known to whoever got the account blocked).
 */
fun asFirstAdmin(user: User): User = user.copy(
    mayEdit = true, mayUploadMedia = true, isAdmin = true,
    status = if (user.status == USER_STATUS_BLOCKED) USER_STATUS_INVITED else user.status,
)

/** The name of a new first administrator: the start of their address */
fun firstAdminName(email: String): String = email.substringBefore('@').takeIf { isUserNameValid(it) } ?: "Administrator"

/** GET /first_admin: whether the login screen offers to invite the administrator */
suspend fun handleFirstAdmin(call: Call): Response =
    jsonResponse(FirstAdminResponse(firstAdminEmail(call.env) != null && countActiveAdministrators(requireDb(call.env)) == 0))

/**
 * POST /first_admin/invite: the invite to FIRST_ADMIN_EMAIL, as administrator, while there is no
 * active administrator. A new address is invited; an invited or blocked one (an administrator
 * blocked by mistake, say) gets the invite again; an active one becomes administrator and gets
 * the email for a new password.
 */
suspend fun handleFirstAdminInvite(call: Call): Response {
    requireWithinLimit(call.env.ACCOUNT_LIMITER, "ACCOUNT_LIMITER", "first_admin")
    val db = requireDb(call.env)
    val email = firstAdminEmail(call.env) ?: throw ServiceException(ERROR_CODE_PERMISSION, "No FIRST_ADMIN_EMAIL configured", 403)
    if (countActiveAdministrators(db) > 0) throw ServiceException(ERROR_CODE_PERMISSION, "There is an administrator", 403)
    val body = call.decodeBody<FirstAdminRequest>()
    val existing = findUserByEmail(db, email)
    if (existing == null) {
        val request = InviteRequest(email, firstAdminName(email), mayEdit = true, mayUploadMedia = true, isAdmin = true, language = body.language)
        val user = insertInvitedUser(db, email, request.name, request, null)
        console.log("First administrator ${user.id} invited")
        sendInvite(call, user, null)
        return jsonResponse(EmptyResponse())
    }
    val user = asFirstAdmin(existing)
    if (user != existing && !updateUser(db, user, oldStatus = existing.status)) {
        throw ServiceException(ERROR_CODE_INVITE, "The user changed meanwhile: try again", 409)
    }
    // Unblocked: without their old password, sessions and tokens; the invite sets a new password
    if (existing.status == USER_STATUS_BLOCKED) forgetPassword(db, user.id)
    console.log("First administrator ${user.id}, ${user.status}: the email again")
    if (user.status == USER_STATUS_INVITED) sendInvite(call, user, null) else sendResetMail(call, user)
    return jsonResponse(EmptyResponse())
}
