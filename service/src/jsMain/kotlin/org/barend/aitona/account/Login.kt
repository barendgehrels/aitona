package org.barend.aitona.account

import org.barend.aitona.authentication.hashPassword
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_LOGIN
import org.barend.aitona.foundation.ERROR_CODE_NO_ACCESS
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.foundation.requireWithinIpLimit
import org.barend.aitona.foundation.requireWithinLimit
import web.http.Response

enum class LoginOutcome { OK, WRONG, BLOCKED }

/**
 * What a login means: WRONG for no user, no password yet, or a wrong password alike, so the
 * answer doesn't tell who is invited. Only with the right password does a blocked user hear so.
 */
fun loginOutcome(user: User?, passwordMatches: Boolean): LoginOutcome = when {
    user == null || !passwordMatches -> LoginOutcome.WRONG
    user.status != USER_STATUS_ACTIVE -> LoginOutcome.BLOCKED
    else -> LoginOutcome.OK
}

/** POST /login: every failure takes about the same time (verifyPassword). */
suspend fun handleLogin(call: Call): Response {
    requireWithinIpLimit(call, call.env.LOGIN_LIMITER, "LOGIN_LIMITER")
    val body = call.decodeBody<LoginRequest>()
    val email = normalizedEmail(body.email)
    if (!isEmailValid(email)) throw ServiceException(ERROR_CODE_LOGIN, "Wrong email address or password", 400)
    // Per address too: guessing one person's password from many IP addresses is slowed down as well
    requireWithinLimit(call.env.LOGIN_LIMITER, "LOGIN_LIMITER", "email:$email")

    val db = requireDb(call.env)
    val user = findUserByEmail(db, email)
    val check = verifyPassword(call.env, user, body.password)
    val outcome = loginOutcome(user, check.matches)
    if (outcome == LoginOutcome.WRONG || user == null) {
        throw ServiceException(ERROR_CODE_LOGIN, "Wrong email address or password", 400)
    }
    if (outcome == LoginOutcome.BLOCKED) {
        console.warn("Login refused: ${user.status}")
        throw ServiceException(ERROR_CODE_NO_ACCESS, "No access", 403)
    }
    if (check.needsRehash) {
        val iterations = passwordIterations(call.env)
        rehashPassword(db, user.id, user.passwordHash!!, hashPassword(body.password, iterations))
        console.log("Password of user ${user.id} rehashed with $iterations iterations")
    }
    val refreshToken = createSession(db, user.id)
    touchLogin(db, user.id)
    return jsonResponse(accountResponse(call.env, user, refreshToken))
}
