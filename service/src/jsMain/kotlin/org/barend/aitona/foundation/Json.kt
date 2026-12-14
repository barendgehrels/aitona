package org.barend.aitona.foundation

import kotlinx.serialization.json.Json
import web.http.BodyInit
import web.http.Headers
import web.http.Response
import web.http.ResponseInit

/** Lenient about extra fields: an older or newer peer still works. */
val serviceJson = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    encodeDefaults = true
}

fun headersOf(vararg pairs: Pair<String, String>): Headers =
    Headers().also { headers -> pairs.forEach { (name, value) -> headers.set(name, value) } }

inline fun <reified T> jsonResponse(body: T, status: Int = 200): Response =
    textResponse(serviceJson.encodeToString(body), "application/json", status)

/**
 * An answer of the service: never cached (some carry tokens, all are for one user) and never
 * sniffed as another type.
 */
fun textResponse(text: String, contentType: String, status: Int = 200): Response =
    Response(
        BodyInit(text),
        ResponseInit(
            status = status.toShort(),
            headers = headersOf("Content-Type" to contentType, "Cache-Control" to "no-store", "X-Content-Type-Options" to "nosniff"),
        ),
    )

/** The JSON bodies of the service are small; a larger one isn't read at all. */
const val MAX_JSON_BODY_LENGTH = 16_384

/**
 * The request's body as T. Only with Content-Type application/json (else a 415): a browser then
 * sends a preflight first, which foreign origins don't pass, so no web page can make its
 * visitors' browsers call the service. Larger than [maxLength] bytes is a 413 (also for a body
 * without Content-Length), anything else a 400.
 */
suspend inline fun <reified T> Call.decodeBody(maxLength: Int = MAX_JSON_BODY_LENGTH): T {
    val contentType = request.headers.get("Content-Type")?.substringBefore(';')?.trim()?.lowercase()
    if (contentType != "application/json") throw ServiceException(ERROR_CODE_GENERAL, "Expected application/json", 415)
    val text = readBodyText(request, maxLength.toLong()) { throw ServiceException(ERROR_CODE_GENERAL, "Request too large", 413) }
    return runCatching { serviceJson.decodeFromString<T>(text) }
        .getOrElse { throw ServiceException(ERROR_CODE_GENERAL, "Invalid request", 400) }
}
