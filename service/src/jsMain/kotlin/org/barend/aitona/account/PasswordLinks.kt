package org.barend.aitona.account

import org.barend.aitona.authentication.hashPassword
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_PASSWORD_LINK
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.foundation.ipLimitKey
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.foundation.requireWithinLimit
import web.http.Response

// The endpoints of the two pages of the links in the emails (docs/ACCOUNTS-PLAN.md, "Two pages"):
// accepting an invite, and a new password. The same code, each with its own token purpose.

/** The page of an invite link: GET /invite, with POST /invite/info and /invite/accept. */
const val PAGE_INVITE = "invite"

/** The page of a forgotten password's link: GET /password, with POST /password/info and /password/set. */
const val PAGE_PASSWORD = "password"

/** The sub-paths of the two pages' endpoints; the page's script gets them in its config. */
const val PATH_INFO = "info"
const val PATH_ACCEPT = "accept"
const val PATH_SET = "set"

private fun deadLink(reason: String): ServiceException {
    console.warn("Password link refused: $reason")
    return ServiceException(ERROR_CODE_PASSWORD_LINK, "This link no longer works", 400)
}

/** The user of [token], if the link can still be used for [purpose]. */
private suspend fun requireLinkUser(call: Call, token: String, purpose: TokenPurpose): User {
    // The login limiter, under its own key: a visit takes a few calls (ACCOUNT_LIMITER is for emails)
    requireWithinLimit(call.env.LOGIN_LIMITER, "LOGIN_LIMITER", "link:" + ipLimitKey(call.clientIp))
    val db = requireDb(call.env)
    val found = findPasswordToken(db, token)
    val user = found?.let { findUser(db, it.userId) }
    linkProblem(found, user, purpose, nowIso())?.let { throw deadLink(it) }
    return user ?: throw deadLink("no user")
}

/** POST /invite/info and /password/info: who the link is for, without using it. */
suspend fun handleLinkInfo(call: Call, purpose: TokenPurpose): Response {
    val body = call.decodeBody<TokenRequest>()
    val user = requireLinkUser(call, body.token, purpose)
    val invitedBy = if (purpose == TokenPurpose.INVITE) user.invitedBy?.let { findUser(requireDb(call.env), it)?.name } else null
    return jsonResponse(TokenInfo(user.name, user.email, invitedBy))
}

/**
 * POST /invite/accept and /password/set: the new password. The token is used up in one
 * statement, so two parallel submits can't both use it; the password is stored only while the
 * user still has the link's status (not blocked meanwhile). All sessions and access tokens of
 * the user end; an invited user becomes active.
 */
suspend fun handleLinkPassword(call: Call, purpose: TokenPurpose): Response {
    val body = call.decodeBody<SetPasswordRequest>()
    val user = requireLinkUser(call, body.token, purpose)
    // The rules before using the token up: a refused password leaves the link working
    requirePasswordRules(call.env, user, body.password)
    val hash = hashPassword(body.password, passwordIterations(call.env))
    val db = requireDb(call.env)
    val userId = consumePasswordToken(db, body.token, purpose) ?: throw deadLink("used meanwhile")
    if (userId != user.id || !replacePassword(db, userId, purpose.userStatus, hash)) throw deadLink("user changed meanwhile")
    console.log(if (purpose == TokenPurpose.INVITE) "User ${user.id} accepted the invite" else "User ${user.id} chose a new password")
    return jsonResponse(EmptyResponse())
}
