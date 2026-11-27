package org.barend.aitona.account

import kotlinx.coroutines.await
import org.barend.aitona.authentication.randomToken
import org.barend.aitona.authentication.tokenHash
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.cloudflare.D1PreparedStatement
import org.barend.aitona.foundation.isoIn
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.importer.Schema

// The tokens of the links in the emails (docs/ACCOUNTS-PLAN.md, "ai_password_tokens"): at most
// one per user, stored as a hash, used once.

private val PASSWORD_TOKENS = Schema.PASSWORD_TOKENS.name

/** What a link is for, how long it works, and the status its user must have. */
enum class TokenPurpose(val dbValue: String, val seconds: Long, val userStatus: String) {
    INVITE("invite", 14L * 24 * 3600, USER_STATUS_INVITED),
    RESET("reset", 3600L, USER_STATUS_ACTIVE),
}

/** At most one reset email per user this often: nobody can flood a mailbox. */
const val RESET_INTERVAL_SECONDS = 5L * 60

/** Our tokens are 43 characters; a longer one isn't looked up at all. */
const val PASSWORD_TOKEN_MAX_LENGTH = 100

private external interface PasswordTokenRow {
    val id: Int
    val user_id: Int
    val purpose: String
    val created_at: String
    val expires_at: String
}

class PasswordToken(val id: Int, val userId: Int, val purpose: TokenPurpose?, val createdAt: String, val expiresAt: String)

private fun PasswordTokenRow.toToken() =
    PasswordToken(id, user_id, TokenPurpose.entries.firstOrNull { it.dbValue == purpose }, created_at, expires_at)

/** Why [token] of [user] can't be used for [purpose], or null when it can. */
fun linkProblem(token: PasswordToken?, user: User?, purpose: TokenPurpose, nowIso: String): String? = when {
    token == null -> "unknown"
    token.purpose != purpose -> "another purpose"
    token.expiresAt <= nowIso -> "expired"
    user == null -> "no user"
    user.status != purpose.userStatus -> "user is ${user.status}"
    else -> null
}

/**
 * A new token of [purpose] for [userId], which replaces the user's previous one: only the latest
 * link works. With [notWithinSeconds], none while the user's previous token is younger than that:
 * then null. One transaction, so a burst of requests makes one token, not several. Expired
 * tokens of anyone go at the same time.
 */
suspend fun createPasswordToken(db: D1Database, userId: Int, purpose: TokenPurpose, notWithinSeconds: Long = 0): String? {
    val token = randomToken()
    val now = nowIso()
    // Older than the interval goes; a younger one stays, and its user_id (unique) stops the insert
    val replaceBefore = if (notWithinSeconds > 0) isoIn(-notWithinSeconds) else "9999"
    val results = db.batch(arrayOf(
        db.prepare("DELETE FROM $PASSWORD_TOKENS WHERE expires_at <= ? OR (user_id = ? AND created_at <= ?)")
            .bind(now, userId, replaceBefore),
        db.prepare(
            "INSERT OR IGNORE INTO $PASSWORD_TOKENS (user_id, purpose, token_hash, created_at, expires_at) VALUES (?, ?, ?, ?, ?)",
        ).bind(userId, purpose.dbValue, tokenHash(token), now, isoIn(purpose.seconds)),
    )).await()
    return token.takeIf { results[1].meta.changes == 1 }
}

suspend fun findPasswordToken(db: D1Database, token: String): PasswordToken? {
    if (token.isEmpty() || token.length > PASSWORD_TOKEN_MAX_LENGTH) return null
    return db.prepare("SELECT * FROM $PASSWORD_TOKENS WHERE token_hash = ?").bind(tokenHash(token))
        .first<PasswordTokenRow>().await()?.toToken()
}

private external interface UserIdRow {
    val user_id: Int
}

/**
 * Uses [token] up: deletes it if it still works for [purpose], and returns its user's id; null
 * when it doesn't (anymore). One statement, so of two parallel submits only one gets the id.
 */
suspend fun consumePasswordToken(db: D1Database, token: String, purpose: TokenPurpose): Int? {
    if (token.isEmpty() || token.length > PASSWORD_TOKEN_MAX_LENGTH) return null
    return db.prepare("DELETE FROM $PASSWORD_TOKENS WHERE token_hash = ? AND purpose = ? AND expires_at > ? RETURNING user_id")
        .bind(tokenHash(token), purpose.dbValue, nowIso()).first<UserIdRow>().await()?.user_id
}

/** Deletes the user's token: the user is blocked. */
fun deletePasswordTokensStatement(db: D1Database, userId: Int): D1PreparedStatement =
    db.prepare("DELETE FROM $PASSWORD_TOKENS WHERE user_id = ?").bind(userId)
