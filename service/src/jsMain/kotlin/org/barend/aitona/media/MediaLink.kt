package org.barend.aitona.media

import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlinx.coroutines.await
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requirePermission
import org.barend.aitona.authentication.hmacSha256
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ENV_MEDIA_LINK_SECRET
import org.barend.aitona.foundation.ERROR_CODE_GENERAL
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.nowSeconds
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.foundation.requireEnv
import org.barend.aitona.foundation.requireWithinCallerLimit
import org.barend.aitona.foundation.tokenMatches
import org.barend.aitona.importer.Schema
import org.barend.aitona.person.MEDIA_LINK_EXPIRES_PARAMETER
import org.barend.aitona.person.MEDIA_LINK_SECONDS
import org.barend.aitona.person.MEDIA_LINK_SIGNATURE_PARAMETER
import org.barend.aitona.person.MEDIA_ORIGINAL
import org.barend.aitona.person.MediaLinkRequest
import org.barend.aitona.person.MediaLinkResponse
import org.barend.aitona.person.isValidSha256
import web.http.Response

// The short-lived links of originals (docs/ACCOUNTS-PLAN.md): a browser cannot send the token, so
// the URL carries an expiry time and an HMAC of the file and that time, with MEDIA_LINK_SECRET.
// (Inactive if `VIEWER_PUBLIC` is true)

/** Tolerated clock difference, in seconds: a link is never valid longer than this beyond its time. */
private const val CLOCK_SKEW_SECONDS = 60L

/** What is signed: the file and the time, so neither can be changed. */
fun mediaLinkMessage(sha256: String, expires: Long): String = "$sha256.$expires"

/** Why the link's time is not acceptable, or null when it is. */
fun mediaLinkTimeProblem(expires: Long?, nowSeconds: Long): String? = when {
    expires == null -> "no time"
    expires <= nowSeconds -> "expired"
    expires > nowSeconds + MEDIA_LINK_SECONDS + CLOCK_SKEW_SECONDS -> "too far ahead"
    else -> null
}

@OptIn(ExperimentalEncodingApi::class)
suspend fun mediaLinkSignature(secret: String, sha256: String, expires: Long): String =
    Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT)
        .encode(hmacSha256(secret.encodeToByteArray(), mediaLinkMessage(sha256, expires).encodeToByteArray()))

/**
 * Whether the request carries a valid, unexpired link of the original [sha256], or of another
 * subject signed the same way (a document: "document:<file>", never a SHA-256).
 */
suspend fun hasValidMediaLink(call: Call, sha256: String): Boolean {
    val signature = call.url.searchParams.get(MEDIA_LINK_SIGNATURE_PARAMETER) ?: return false
    val expires = call.url.searchParams.get(MEDIA_LINK_EXPIRES_PARAMETER)?.toLongOrNull()
    mediaLinkTimeProblem(expires, nowSeconds())?.let {
        console.warn("Media link refused: $it")
        return false
    }
    val secret = requireEnv(call.env.MEDIA_LINK_SECRET, ENV_MEDIA_LINK_SECRET)
    val valid = tokenMatches(signature, mediaLinkSignature(secret, sha256, expires!!))
    if (!valid) console.warn("Media link refused: wrong signature")
    return valid
}

/** POST /media/link: a URL of the original that is valid for MEDIA_LINK_SECONDS. */
suspend fun handleMediaLink(call: Call): Response {
    requirePermission(call, Permission.VIEW_MEDIA)
    requireWithinCallerLimit(call, call.env.READ_LIMITER, "READ_LIMITER", "link")
    val request = call.decodeBody<MediaLinkRequest>()
    if (!isValidSha256(request.sha256)) throw ServiceException(ERROR_CODE_GENERAL, "Not found", 404)
    requireDb(call.env).prepare("SELECT id FROM ${Schema.MEDIA.name} WHERE sha256 = ? LIMIT 1")
        .bind(request.sha256).first<Any>().await() ?: throw ServiceException(ERROR_CODE_GENERAL, "Not found", 404)
    val secret = requireEnv(call.env.MEDIA_LINK_SECRET, ENV_MEDIA_LINK_SECRET)
    val expires = nowSeconds() + MEDIA_LINK_SECONDS
    val signature = mediaLinkSignature(secret, request.sha256, expires)
    val url = "${call.url.origin}/media/${request.sha256}/$MEDIA_ORIGINAL" +
        "?$MEDIA_LINK_EXPIRES_PARAMETER=$expires&$MEDIA_LINK_SIGNATURE_PARAMETER=$signature"
    return jsonResponse(MediaLinkResponse(url))
}
