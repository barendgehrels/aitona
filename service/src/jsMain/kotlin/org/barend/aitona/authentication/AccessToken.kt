package org.barend.aitona.authentication

import kotlinx.serialization.Serializable
import org.barend.aitona.foundation.serviceJson

// The access token (docs/ACCOUNTS-PLAN.md, "Access token"): a JWT signed with HS256 and
// TOKEN_SECRET. Its key id is derived from the secret, so TOKEN_SECRET_PREVIOUS keeps the tokens
// of the old secret valid while rotating.

/** How long an access token is valid. */
const val ACCESS_TOKEN_SECONDS = 3600L

/** Our tokens are far shorter; a longer one isn't parsed at all. */
const val ACCESS_TOKEN_MAX_LENGTH = 1024

private const val ISSUER = "aitona"

/** Tolerated clock difference between worker instances, in seconds. */
private const val CLOCK_SKEW_SECONDS = 60L

/** A secret shorter than this is refused: openssl rand -base64 32 gives 44 characters. */
const val TOKEN_SECRET_MIN_LENGTH = 32

@Serializable
private data class JwtHeader(val alg: String = "", val typ: String = "", val kid: String = "")

@Serializable
private data class JwtPayload(val iss: String = "", val sub: String = "", val iat: Long = 0, val exp: Long = 0)

private val json = serviceJson

/** Per isolate: the key id is a hash, and every authenticated request needs it. */
private val keyIds = mutableMapOf<String, String>()

/** The key id of [secret]: the first characters of its SHA-256, which tell nothing about it. */
suspend fun keyId(secret: String): String =
    keyIds[secret] ?: base64Url.encode(sha256(secret.encodeToByteArray())).take(8).also { keyIds[secret] = it }

private fun part(text: String) = base64Url.encode(text.encodeToByteArray())

/** A token for user [userId], issued at [nowSeconds]. */
suspend fun signAccessToken(secret: String, userId: Int, nowSeconds: Long): String {
    val header = part(json.encodeToString(JwtHeader("HS256", "JWT", keyId(secret))))
    val payload = part(json.encodeToString(JwtPayload(ISSUER, userId.toString(), nowSeconds, nowSeconds + ACCESS_TOKEN_SECONDS)))
    val signature = base64Url.encode(hmacSha256(secret.encodeToByteArray(), "$header.$payload".encodeToByteArray()))
    return "$header.$payload.$signature"
}

/** The verified token's user, or why it isn't valid. */
sealed interface AccessTokenCheck {
    /** [issuedAt]: Unix seconds, compared with the user's tokens_valid_after. */
    data class Valid(val userId: Int, val issuedAt: Long) : AccessTokenCheck
    data class Invalid(val reason: String) : AccessTokenCheck
}

/**
 * Checks [token] against [secrets] (the current one first, then the previous one, if any): the
 * signature of the secret its key id names, the claims, and the time.
 */
suspend fun verifyAccessToken(token: String, secrets: List<String>, nowSeconds: Long): AccessTokenCheck {
    if (token.length > ACCESS_TOKEN_MAX_LENGTH) return AccessTokenCheck.Invalid("too long")
    val parts = token.split('.')
    if (parts.size != 3 || parts.any { it.isEmpty() }) return AccessTokenCheck.Invalid("not a JWT")
    val (header, payload, signature) = try {
        Triple(
            json.decodeFromString<JwtHeader>(base64Url.decode(parts[0]).decodeToString()),
            json.decodeFromString<JwtPayload>(base64Url.decode(parts[1]).decodeToString()),
            base64Url.decode(parts[2]),
        )
    } catch (e: Exception) {
        return AccessTokenCheck.Invalid("not a JWT")
    }
    // Only HS256: never "none", never an algorithm the token chooses itself
    if (header.alg != "HS256") return AccessTokenCheck.Invalid("alg is not HS256")
    val secret = secrets.firstOrNull { keyId(it) == header.kid } ?: return AccessTokenCheck.Invalid("unknown kid")
    val expected = hmacSha256(secret.encodeToByteArray(), "${parts[0]}.${parts[1]}".encodeToByteArray())
    if (!constantTimeEquals(signature, expected)) return AccessTokenCheck.Invalid("bad signature")
    val userId = payload.sub.toIntOrNull()?.takeIf { it > 0 }
    return when {
        payload.iss != ISSUER -> AccessTokenCheck.Invalid("wrong iss")
        payload.exp <= nowSeconds -> AccessTokenCheck.Invalid("expired")
        payload.iat > nowSeconds + CLOCK_SKEW_SECONDS -> AccessTokenCheck.Invalid("issued in the future")
        // The service never signs a longer one: one forged with a leaked secret can't last longer either
        payload.exp - payload.iat > ACCESS_TOKEN_SECONDS -> AccessTokenCheck.Invalid("valid too long")
        userId == null -> AccessTokenCheck.Invalid("invalid sub")
        else -> AccessTokenCheck.Valid(userId, payload.iat)
    }
}
