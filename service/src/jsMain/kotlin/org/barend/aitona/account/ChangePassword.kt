package org.barend.aitona.account

import org.barend.aitona.authentication.hashPassword
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_CHANGE_PASSWORD
import org.barend.aitona.foundation.ERROR_CODE_SESSION_EXPIRED
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.ipLimitKey
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.foundation.requireWithinLimit
import web.http.Response

/**
 * POST /change_password: the current password is checked too, so someone with an unlocked phone
 * can't take the account over. All sessions and access tokens end; this device gets new ones.
 */
suspend fun handleChangePassword(call: Call): Response {
    val user = requireUser(call)
    // The current password can be guessed here too: LOGIN_LIMITER per user (not by address,
    // which anyone can use up), and the same count of wrong passwords and lock as /login
    requireWithinLimit(call.env.LOGIN_LIMITER, "LOGIN_LIMITER", "user:${user.id}")
    val body = call.decodeBody<ChangePasswordRequest>()
    val db = requireDb(call.env)
    val network = ipLimitKey(call.clientIp)
    val matches = verifyPassword(call.env, user, body.currentPassword).matches
    if (isLoginLocked(db, user.id, network)) {
        throw ServiceException(ERROR_CODE_CHANGE_PASSWORD, "Wrong current password", 400)
    }
    if (!matches) {
        countLoginFailure(db, user.id, network)
        throw ServiceException(ERROR_CODE_CHANGE_PASSWORD, "Wrong current password", 400)
    }
    clearLoginFailures(db, user.id, network)
    requirePasswordRules(call.env, user, body.password)
    if (!replacePassword(db, user.id, USER_STATUS_ACTIVE, hashPassword(body.password, passwordIterations(call.env)))) {
        throw ServiceException(ERROR_CODE_SESSION_EXPIRED, "No access", 401)   // blocked meanwhile
    }
    val refreshToken = createSession(db, user.id)
    console.log("User ${user.id} changed their password")
    return jsonResponse(accountResponse(call.env, user, refreshToken))
}
