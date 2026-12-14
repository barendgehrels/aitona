package org.barend.aitona.account

import kotlinx.coroutines.await
import org.barend.aitona.authentication.randomToken
import org.barend.aitona.authentication.tokenHash
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.cloudflare.D1PreparedStatement
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_PERMISSION
import org.barend.aitona.foundation.ERROR_CODE_SESSION_EXPIRED
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.isoIn
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.importer.Schema
import web.http.Response

// The upload tokens (Schema.UPLOAD_TOKENS): the CLI uploads the media of a GEDCOM file with one,
// instead of logging in. Stored as a hash, one per user, valid for a few hours; on every request
// its user must still be active and may still upload. Blocking or deleting the user ends it.

private val UPLOAD_TOKENS = Schema.UPLOAD_TOKENS.name

/** Long enough for thousands of photos */
const val UPLOAD_TOKEN_SECONDS = 6L * 3600

/** Tells an upload token from an access token, which has dots */
const val UPLOAD_TOKEN_PREFIX = "upload_"

private external interface UploadTokenRow {
    val user_id: Int
    val expires_at: String
}

/** A new upload token for [userId], which replaces their previous one; expired ones of anyone go too */
suspend fun createUploadToken(db: D1Database, userId: Int): UploadTokenResponse {
    val token = UPLOAD_TOKEN_PREFIX + randomToken()
    val now = nowIso()
    val expiresAt = isoIn(UPLOAD_TOKEN_SECONDS)
    db.batch(arrayOf(
        db.prepare("DELETE FROM $UPLOAD_TOKENS WHERE expires_at <= ? OR user_id = ?").bind(now, userId),
        db.prepare("INSERT INTO $UPLOAD_TOKENS (user_id, token_hash, created_at, expires_at) VALUES (?, ?, ?, ?)")
            .bind(userId, tokenHash(token), now, expiresAt),
    )).await()
    return UploadTokenResponse(token, expiresAt)
}

/** The user of a valid upload [token], or null */
suspend fun uploadTokenUser(db: D1Database, token: String, nowIso: String): Int? {
    if (!token.startsWith(UPLOAD_TOKEN_PREFIX) || token.length > PASSWORD_TOKEN_MAX_LENGTH) return null
    val row = db.prepare("SELECT user_id, expires_at FROM $UPLOAD_TOKENS WHERE token_hash = ?").bind(tokenHash(token))
        .first<UploadTokenRow>().await() ?: return null
    return row.user_id.takeIf { row.expires_at > nowIso }
}

fun deleteUploadTokensStatement(db: D1Database, userId: Int): D1PreparedStatement =
    db.prepare("DELETE FROM $UPLOAD_TOKENS WHERE user_id = ?").bind(userId)

/**
 * Uploading media: the user of an upload token or of an access token, with all of [permissions].
 * An unknown or expired upload token is a 401: the CLI says to get a new one.
 */
suspend fun requireUploader(call: Call, vararg permissions: Permission): User {
    val token = call.token
    val user = if (token != null && token.startsWith(UPLOAD_TOKEN_PREFIX)) {
        val db = requireDb(call.env)
        uploadTokenUser(db, token, nowIso())?.let { findUser(db, it) }?.takeIf { it.status == USER_STATUS_ACTIVE }
            ?.also { call.user = it }
            ?: throw ServiceException(ERROR_CODE_SESSION_EXPIRED, "The upload token is not valid (any more): get a new one", 401)
    } else {
        requireUser(call)
    }
    if (!user.permissions.containsAll(permissions.toList())) throw ServiceException(ERROR_CODE_PERMISSION, "Not allowed", 403)
    return user
}

/** POST /upload_token: a new upload token, for a user with UPLOAD_MEDIA */
suspend fun handleUploadToken(call: Call): Response {
    val user = requirePermission(call, Permission.UPLOAD_MEDIA)
    val answer = createUploadToken(requireDb(call.env), user.id)
    console.log("Upload token for user ${user.id}, until ${answer.expiresAt}")
    return jsonResponse(answer)
}
