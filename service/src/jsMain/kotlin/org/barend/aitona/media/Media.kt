package org.barend.aitona.media

import kotlinx.coroutines.await
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requireImportTokenOr
import org.barend.aitona.account.requireReader
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_MEDIA_LINK
import org.barend.aitona.foundation.isTreePublic
import org.barend.aitona.foundation.ERROR_CODE_GENERAL
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.headersOf
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.foundation.requireImages
import org.barend.aitona.foundation.requireMedia
import org.barend.aitona.foundation.serviceJson
import org.barend.aitona.importer.Schema
import org.barend.aitona.person.MAX_MEDIA_BYTES
import org.barend.aitona.person.MEDIA_DISPLAY
import org.barend.aitona.person.MEDIA_DISPLAY_SIZE
import org.barend.aitona.person.MEDIA_FILE_PARAMETER
import org.barend.aitona.person.MEDIA_LINK_SIGNATURE_PARAMETER
import org.barend.aitona.person.MEDIA_ORIGINAL
import org.barend.aitona.person.MediaUploadResponse
import org.barend.aitona.person.MissingMediaRequest
import org.barend.aitona.person.MissingMediaResponse
import org.barend.aitona.person.canHaveDisplay
import org.barend.aitona.person.contentTypeOf
import org.barend.aitona.person.isValidSha256
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.get
import web.http.Response
import web.http.ResponseInit
import kotlin.js.Promise
import kotlin.js.json

private val MEDIA = Schema.MEDIA.name
private const val MAX_FILE_LENGTH = 1000
private const val DISPLAY_QUALITY = 80

private external interface MediaRow {
    val file: String
    val sha256: String?
    val r2_key: String?
    val display_key: String?
    val content_type: String?
}

/** POST /media/missing: which of the given files must be uploaded, because they are new or changed */
suspend fun handleMissingMedia(call: Call): Response {
    requireImportTokenOr(call, Permission.UPLOAD_MEDIA)
    val request = decode<MissingMediaRequest>(call)
    // All rows at once: a few thousand at most, and no limit on bound parameters
    val stored = queryAll<MediaRow>(call, "SELECT file, sha256 FROM $MEDIA").associate { it.file to it.sha256 }
    val missing = request.files.filter { stored[it.file] != it.sha256 }.map { it.file }.distinct()
    return jsonResponse(MissingMediaResponse(missing))
}

/**
 * POST /media?file=<path>: one media file, the bytes as the body. The original goes to R2 by its
 * sha256 (so the same photo under two paths is stored once); for an image also a WebP of at most
 * 1024 px, made by Cloudflare Images. Uploading a path again replaces what it refers to.
 */
suspend fun handleUploadMedia(call: Call): Response {
    requireImportTokenOr(call, Permission.UPLOAD_MEDIA)
    val file = call.url.searchParams.get(MEDIA_FILE_PARAMETER)?.takeIf { it.isNotBlank() && it.length <= MAX_FILE_LENGTH }
        ?: throw ServiceException(ERROR_CODE_GENERAL, "Missing or invalid file", 400)
    val upload = readMediaBody(call, file)
    return jsonResponse(storeMedia(call, file, upload))
}

/** The bytes of an upload, with their type (declared, else by [file]'s extension) and sha256 */
internal class MediaUpload(val buffer: ArrayBuffer, val contentType: String, val sha256: String)

/** The body of a media upload: not empty, not too large */
internal suspend fun readMediaBody(call: Call, file: String): MediaUpload {
    val declaredLength = call.request.headers.get("Content-Length")?.toLongOrNull()
    if (declaredLength != null && declaredLength > MAX_MEDIA_BYTES) tooLarge()
    val buffer = call.request.asDynamic().arrayBuffer().unsafeCast<Promise<ArrayBuffer>>().await()
    if (buffer.byteLength > MAX_MEDIA_BYTES) tooLarge()
    if (buffer.byteLength == 0) throw ServiceException(ERROR_CODE_GENERAL, "Empty file", 400)
    val declaredType = call.request.headers.get("Content-Type")?.substringBefore(';')?.trim()
    val contentType = declaredType?.takeIf { it.isNotEmpty() && it != "application/octet-stream" } ?: contentTypeOf(file)
    return MediaUpload(buffer, contentType, sha256Hex(buffer))
}

/**
 * Stores [upload] under the path [file]: the original goes to R2 by its sha256 (so the same photo
 * under two paths is stored once); for an image also a WebP of at most 1024 px, made by
 * Cloudflare Images. Storing a path again replaces what it refers to.
 */
internal suspend fun storeMedia(call: Call, file: String, upload: MediaUpload): MediaUploadResponse {
    val db = requireDb(call.env)
    val bucket = requireMedia(call.env)
    val buffer = upload.buffer
    val contentType = upload.contentType
    val sha256 = upload.sha256
    val originalKey = "$MEDIA_ORIGINAL/$sha256"
    bucket.put(originalKey, buffer, json("httpMetadata" to json("contentType" to contentType))).await()

    var displayKey: String? = null
    var width: Int? = null
    var height: Int? = null
    if (canHaveDisplay(contentType)) {
        val images = requireImages(call.env)
        try {
            val info = images.info(stream(buffer)).await()
            width = info.width
            height = info.height
            val result = images.input(stream(buffer))
                .transform(json("width" to MEDIA_DISPLAY_SIZE, "height" to MEDIA_DISPLAY_SIZE, "fit" to "scale-down"))
                .output(json("format" to "image/webp", "quality" to DISPLAY_QUALITY))
                .await()
            val webp = result.response().arrayBuffer().unsafeCast<Promise<ArrayBuffer>>().await()
            val key = "$MEDIA_DISPLAY/$sha256.webp"
            bucket.put(key, webp, json("httpMetadata" to json("contentType" to "image/webp"))).await()
            displayKey = key
        } catch (e: Throwable) {
            // Stored without display copy: the original can still be opened
            console.warn("No display copy of $file ($contentType): ${e.message}")
        }
    }

    db.prepare(
        """INSERT INTO $MEDIA (file, r2_key, display_key, content_type, byte_count, width, height, sha256)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?)
           ON CONFLICT(file) DO UPDATE SET r2_key = excluded.r2_key, display_key = excluded.display_key,
             content_type = excluded.content_type, byte_count = excluded.byte_count,
             width = excluded.width, height = excluded.height, sha256 = excluded.sha256""",
    ).bind(file, originalKey, displayKey, contentType, buffer.byteLength, width, height, sha256).run().await()

    return MediaUploadResponse(file, sha256, buffer.byteLength.toLong(), displayKey != null, width, height)
}

/**
 * GET /media/<sha256>/original or /display: the file from R2. Its URL changes with its contents,
 * so it can be cached for good, by the reader's own app only (private).
 */
suspend fun handleGetMedia(call: Call, sha256: String, variant: String): Response {
    if (!isValidSha256(sha256) || variant !in setOf(MEDIA_ORIGINAL, MEDIA_DISPLAY)) notFound()
    requireMediaReader(call, sha256, variant)
    val row = requireDb(call.env)
        .prepare("SELECT file, r2_key, display_key, content_type FROM $MEDIA WHERE sha256 = ? LIMIT 1")
        .bind(sha256).first<MediaRow>().await() ?: notFound()
    val key = (if (variant == MEDIA_DISPLAY) row.display_key else row.r2_key) ?: notFound()
    val stored = requireMedia(call.env).get(key).await() ?: notFound()
    val contentType = if (variant == MEDIA_DISPLAY) "image/webp" else row.content_type ?: "application/octet-stream"
    val original = row.file.substringAfterLast('/').substringAfterLast('\\').replace("\"", "")
    val name = if (variant == MEDIA_DISPLAY) original.substringBeforeLast('.') + ".webp" else original
    return Response(
        stored.body.unsafeCast<web.http.BodyInit>(),
        ResponseInit(headers = headersOf(
            "Content-Type" to contentType,
            "Content-Disposition" to "inline; filename=\"$name\"",
            "Cache-Control" to "private, max-age=31536000, immutable",
        )),
    )
}

/**
 * A display copy: a user with VIEW_MEDIA (the app sends the token). An original also with a
 * short-lived link (opened in the browser, which cannot send the token).
 */
private suspend fun requireMediaReader(call: Call, sha256: String, variant: String) {
    if (isTreePublic(call.env)) return
    if (variant == MEDIA_ORIGINAL && call.url.searchParams.get(MEDIA_LINK_SIGNATURE_PARAMETER) != null) {
        if (!hasValidMediaLink(call, sha256)) {
            throw ServiceException(ERROR_CODE_MEDIA_LINK, "This link has expired: open the original again from Aitona", 403)
        }
        return
    }
    requireReader(call, Permission.VIEW_MEDIA)
}

private suspend inline fun <reified T> decode(call: Call): T {
    val text = (call.request.asDynamic().text() as Promise<String>).await()
    return runCatching { serviceJson.decodeFromString<T>(text) }
        .getOrElse { throw ServiceException(ERROR_CODE_GENERAL, "Invalid request", 400) }
}

private suspend fun <T> queryAll(call: Call, sql: String): List<T> {
    val result: dynamic = requireDb(call.env).prepare(sql).asDynamic().all().unsafeCast<Promise<dynamic>>().await()
    return (result.results as Array<T>).toList()
}

/** A fresh stream of the bytes: a stream can be read once */
private fun stream(buffer: ArrayBuffer): dynamic = js("new Response(buffer).body")

internal suspend fun sha256Hex(buffer: ArrayBuffer): String {
    val digest = js("crypto.subtle.digest('SHA-256', buffer)").unsafeCast<Promise<ArrayBuffer>>().await()
    val bytes = Uint8Array(digest)
    return buildString {
        for (i in 0 until bytes.length) {
            val b = bytes[i].toInt() and 0xff
            append(HEX[b shr 4]).append(HEX[b and 0xf])
        }
    }
}

private const val HEX = "0123456789abcdef"

private fun tooLarge(): Nothing = throw ServiceException(ERROR_CODE_GENERAL, "File larger than $MAX_MEDIA_BYTES bytes", 413)

private fun notFound(): Nothing = throw ServiceException(ERROR_CODE_GENERAL, "Not found", 404)
