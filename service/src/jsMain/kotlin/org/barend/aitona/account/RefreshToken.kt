package org.barend.aitona.account

import org.barend.aitona.authentication.tokenHash
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_REFRESH_TOKEN
import org.barend.aitona.foundation.ERROR_CODE_SESSION_EXPIRED
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.isoIn
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.foundation.requireDb
import web.http.Response

private fun sessionExpired() = ServiceException(ERROR_CODE_SESSION_EXPIRED, "Session expired", 400)

/**
 * The new refresh token of [token]'s session, and its user; a SESSION_EXPIRED when there is
 * none. A stolen token, an expired session and a user who is no longer active end the session;
 * an unknown secret doesn't.
 */
suspend fun refreshSession(db: D1Database, token: RefreshToken): Pair<String, User> {
    val presentedHash = tokenHash(token.secret)
    // Twice at most: a parallel refresh may change the session between reading and writing it
    repeat(2) {
        val session = findSession(db, token.sessionId) ?: throw sessionExpired()
        val decision = refreshDecision(session, presentedHash, nowIso(), isoIn(-REFRESH_RETRY_SECONDS))
        if (decision == RefreshDecision.UNKNOWN) throw sessionExpired()
        if (decision == RefreshDecision.EXPIRED || decision == RefreshDecision.STOLEN) {
            if (decision == RefreshDecision.STOLEN) console.warn("Session ${session.id} ended: its previous refresh token came back")
            deleteSession(db, session.id)
            throw sessionExpired()
        }
        val user = findUser(db, session.userId)?.takeIf { it.status == USER_STATUS_ACTIVE } ?: run {
            deleteSession(db, session.id)
            throw sessionExpired()
        }
        rotateSession(db, session, decision)?.let { return it to user }
    }
    throw sessionExpired()
}

/** POST /refresh_token: new tokens, for an active user only, with their current permissions. */
suspend fun handleRefreshToken(call: Call): Response {
    val body = call.decodeBody<RefreshTokenRequest>()
    val token = parseRefreshToken(body.refreshToken)
        ?: throw ServiceException(ERROR_CODE_REFRESH_TOKEN, "Invalid refresh token", 400)
    val db = requireDb(call.env)
    val (refreshToken, user) = refreshSession(db, token)
    touchLogin(db, user.id)
    return jsonResponse(accountResponse(call.env, user, refreshToken))
}

/** POST /logout: ends the session of the refresh token. Always OK: an unknown token is gone already. */
suspend fun handleLogout(call: Call): Response {
    val body = call.decodeBody<RefreshTokenRequest>()
    val token = parseRefreshToken(body.refreshToken)
    if (token != null) {
        val db = requireDb(call.env)
        val session = findSession(db, token.sessionId)
        // Only with a secret of the session itself: an id alone ends nobody's session
        val hash = tokenHash(token.secret)
        if (session != null && (hash == session.tokenHash || hash == session.previousHash)) deleteSession(db, session.id)
    }
    return jsonResponse(EmptyResponse())
}
