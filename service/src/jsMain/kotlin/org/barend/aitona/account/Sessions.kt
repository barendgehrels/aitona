package org.barend.aitona.account

import kotlinx.coroutines.await
import org.barend.aitona.authentication.randomToken
import org.barend.aitona.authentication.tokenHash
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.cloudflare.D1PreparedStatement
import org.barend.aitona.foundation.isoIn
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.importer.Schema

// The sessions (docs/ACCOUNTS-PLAN.md, "Refresh token"): one row per logged-in device. Its refresh
// token is "<id>.<secret>", and the row keeps the hash of the secret, which changes on every
// refresh, and of the one before. Only a secret of the session itself can end it: an id with a
// made-up secret changes nothing.

private val SESSIONS = Schema.SESSIONS.name

/** A session ends after this long without a refresh. */
const val SESSION_SECONDS = 180L * 24 * 3600

/** The previous refresh token still works this long after the rotation: a retry, not a theft. */
const val REFRESH_RETRY_SECONDS = 60L

/** Our refresh tokens are about 50 characters; a longer one isn't looked up at all. */
const val REFRESH_TOKEN_MAX_LENGTH = 100

private external interface SessionRow {
    val id: Int
    val user_id: Int
    val token_hash: String
    val previous_hash: String?
    val rotated_at: String
    val expires_at: String
}

class Session(val id: Int, val userId: Int, val tokenHash: String, val previousHash: String?, val rotatedAt: String, val expiresAt: String)

private fun SessionRow.toSession() = Session(id, user_id, token_hash, previous_hash, rotated_at, expires_at)

/** A refresh token's parts: the session's id and the secret. */
class RefreshToken(val sessionId: Int, val secret: String) {
    override fun toString() = "$sessionId.$secret"
}

/** The parts of [token]; null when it isn't one of ours. */
fun parseRefreshToken(token: String): RefreshToken? {
    if (token.length > REFRESH_TOKEN_MAX_LENGTH) return null
    val id = token.substringBefore('.', "").toIntOrNull()?.takeIf { it > 0 } ?: return null
    val secret = token.substringAfter('.').takeIf { it.isNotEmpty() && '.' !in it } ?: return null
    return RefreshToken(id, secret)
}

/** What a refresh token means for its session. */
enum class RefreshDecision {
    /** The current secret: a new one. */
    ROTATE,

    /** The previous secret, just after the rotation: the answer got lost, a new one again. */
    RETRY,

    /** The previous secret, later: two parties have it, so the session ends. */
    STOLEN,

    /** A secret the session doesn't know (too old, or made up): refused, and the session stays. */
    UNKNOWN,

    /** The session is over. */
    EXPIRED,
}

/** [presentedHash]: the hash of the secret the app sent; times in ISO, as stored. */
fun refreshDecision(session: Session, presentedHash: String, nowIso: String, retryLimitIso: String): RefreshDecision = when {
    session.expiresAt <= nowIso -> RefreshDecision.EXPIRED
    presentedHash == session.tokenHash -> RefreshDecision.ROTATE
    presentedHash != session.previousHash -> RefreshDecision.UNKNOWN
    session.rotatedAt >= retryLimitIso -> RefreshDecision.RETRY
    else -> RefreshDecision.STOLEN
}

private external interface IdRow {
    val id: Int
}

/** A new session of [userId]: its refresh token. Expired sessions of anyone go at the same time. */
suspend fun createSession(db: D1Database, userId: Int): String {
    val secret = randomToken()
    val now = nowIso()
    db.prepare("DELETE FROM $SESSIONS WHERE expires_at <= ?").bind(now).run().await()
    val row = db.prepare(
        "INSERT INTO $SESSIONS (user_id, token_hash, rotated_at, created_at, expires_at) VALUES (?, ?, ?, ?, ?) RETURNING id",
    ).bind(userId, tokenHash(secret), now, now, isoIn(SESSION_SECONDS)).first<IdRow>().await()
        ?: throw IllegalStateException("Session row missing after its insert")
    return RefreshToken(row.id, secret).toString()
}

suspend fun findSession(db: D1Database, id: Int): Session? =
    db.prepare("SELECT * FROM $SESSIONS WHERE id = ?").bind(id).first<SessionRow>().await()?.toSession()

/**
 * The session gets a new secret, and lives another SESSION_SECONDS; null when the session
 * changed since it was read (a parallel refresh), so the caller decides again. The replaced
 * secret becomes the previous one. A retry keeps the time of the rotation, so the minute of
 * grace doesn't grow: if a thief retries with an old secret in that minute, whoever comes back
 * with the replaced one after it ends the session. Only the newest answer's token works, so the
 * app keeps the token of the latest answer.
 */
suspend fun rotateSession(db: D1Database, session: Session, decision: RefreshDecision): String? {
    val secret = randomToken()
    val rotatedAt = if (decision == RefreshDecision.ROTATE) nowIso() else session.rotatedAt
    val statement = db.prepare(
        "UPDATE $SESSIONS SET token_hash = ?, previous_hash = ?, rotated_at = ?, expires_at = ? WHERE id = ? AND token_hash = ?",
    ).bind(tokenHash(secret), session.tokenHash, rotatedAt, isoIn(SESSION_SECONDS), session.id, session.tokenHash)
    if (statement.run().await().meta.changes != 1) return null
    return RefreshToken(session.id, secret).toString()
}

suspend fun deleteSession(db: D1Database, id: Int) {
    db.prepare("DELETE FROM $SESSIONS WHERE id = ?").bind(id).run().await()
}

/** Ends all sessions of a user: blocked. */
fun deleteSessionsStatement(db: D1Database, userId: Int): D1PreparedStatement =
    db.prepare("DELETE FROM $SESSIONS WHERE user_id = ?").bind(userId)
