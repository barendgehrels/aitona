package org.barend.aitona.media

import kotlin.js.Promise
import kotlin.js.json
import kotlinx.coroutines.await
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requireReader
import org.barend.aitona.account.requireUploader
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_GENERAL
import org.barend.aitona.foundation.ERROR_CODE_MEDIA_LINK
import org.barend.aitona.foundation.Env
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.fileResponse
import org.barend.aitona.foundation.isViewerPublic
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.foundation.readBody
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.foundation.requireImages
import org.barend.aitona.foundation.requireMedia
import org.barend.aitona.foundation.requireWithinCallerLimit
import org.barend.aitona.foundation.serviceJson
import org.barend.aitona.importer.Schema
import org.barend.aitona.person.CONTENT_TYPE_UNKNOWN
import org.barend.aitona.person.History
import org.barend.aitona.person.MAX_MEDIA_BYTES
import org.barend.aitona.person.MEDIA_DISPLAY
import org.barend.aitona.person.MEDIA_DISPLAY_SIZE
import org.barend.aitona.person.MEDIA_FILE_PARAMETER
import org.barend.aitona.person.MEDIA_LINK_SECONDS
import org.barend.aitona.person.MEDIA_LINK_SIGNATURE_PARAMETER
import org.barend.aitona.person.MEDIA_ORIGINAL
import org.barend.aitona.person.MediaUploadResponse
import org.barend.aitona.person.MissingMediaRequest
import org.barend.aitona.person.MissingMediaResponse
import org.barend.aitona.person.canHaveDisplay
import org.barend.aitona.person.changeDate
import org.barend.aitona.person.contentTypeOf
import org.barend.aitona.person.isValidSha256
import org.barend.aitona.person.safeContentType
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Uint8Array
import org.khronos.webgl.get
import web.http.Response

private val MEDIA = Schema.MEDIA.name
private const val MAX_FILE_LENGTH = 1000
private const val DISPLAY_QUALITY = 80
const val DISPLAY_CACHE_SECONDS = 24 * 60 * 60

/** The body of /media/missing: a path and a sha256 per file, for some thousands of files */
private const val MAX_MISSING_MEDIA_BODY_LENGTH = 2_000_000

private external interface StoredMediaRow {
    val id: Int
    val sha256: String?
}

private external interface MediaRow {
    val file: String
    val sha256: String?
    val r2_key: String?
    val display_key: String?
    val content_type: String?
    val width: Int?
    val height: Int?
}

/** POST /media/missing: which of the given files must be uploaded, because they are new or changed */
suspend fun handleMissingMedia(call: Call): Response {
    requireUploader(call, Permission.UPLOAD_MEDIA)
    // The paths of all media files: larger than other bodies
    val request = call.decodeBody<MissingMediaRequest>(MAX_MISSING_MEDIA_BODY_LENGTH)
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
    requireUploader(call, Permission.UPLOAD_MEDIA)
    requireWithinCallerLimit(call, call.env.UPLOAD_LIMITER, "UPLOAD_LIMITER", "upload")
    val file = call.url.searchParams.get(MEDIA_FILE_PARAMETER)?.takeIf { it.isNotBlank() && it.length <= MAX_FILE_LENGTH }
        ?: throw ServiceException(ERROR_CODE_GENERAL, "Missing or invalid file", 400)
    val upload = readMediaBody(call, file)
    return jsonResponse(storeMedia(call, file, upload))
}

/** The bytes of an upload, with their type (declared, else by [file]'s extension) and sha256 */
internal class MediaUpload(val buffer: ArrayBuffer, val contentType: String, val sha256: String)

/** The body of a media upload: not empty, not too large */
internal suspend fun readMediaBody(call: Call, file: String): MediaUpload {
    val max = maxMediaBytes(call.env)
    val buffer = readBody(call.request, max) { tooLarge(max) }
    if (buffer.byteLength == 0) throw ServiceException(ERROR_CODE_GENERAL, "Empty file", 400)
    val declaredType = call.request.headers.get("Content-Type")?.substringBefore(';')?.trim()
    val contentType = safeContentType(declaredType?.takeIf { it.isNotEmpty() && it != CONTENT_TYPE_UNKNOWN } ?: contentTypeOf(file))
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
    // The same bytes under another path: stored already, with their display copy (if it could be
    // made), so neither R2 nor Cloudflare Images is used again
    val known = db.prepare("SELECT display_key, width, height FROM $MEDIA WHERE sha256 = ? AND r2_key = ? ORDER BY id LIMIT 1")
        .bind(sha256, originalKey).first<MediaRow>().await()
    // The database is not trusted: after a bucket was emptied or replaced, rows can name objects that
    // are gone, and uploading the same bytes again must put them back
    if (bucket.head(originalKey).await() == null) {
        bucket.put(originalKey, buffer, json("httpMetadata" to json("contentType" to contentType))).await()
    }

    var displayKey: String? = known?.display_key?.takeIf { bucket.head(it).await() != null }
    var width: Int? = known?.width
    var height: Int? = known?.height
    if (displayKey == null && canHaveDisplay(contentType)) {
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

    val upsert = db.prepare(
        """INSERT INTO $MEDIA (file, r2_key, display_key, content_type, byte_count, width, height, sha256)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?)
           ON CONFLICT(file) DO UPDATE SET r2_key = excluded.r2_key, display_key = excluded.display_key,
             content_type = excluded.content_type, byte_count = excluded.byte_count,
             width = excluded.width, height = excluded.height, sha256 = excluded.sha256""",
    ).bind(file, originalKey, displayKey, contentType, buffer.byteLength, width, height, sha256)
    // Other bytes for a path in use: everyone who links it sees the new file, so it is in the history
    val old = db.prepare("SELECT id, sha256 FROM $MEDIA WHERE file = ?").bind(file).first<StoredMediaRow>().await()
    val history = old?.takeIf { it.sha256 != sha256 }?.let { History(call.user?.id, changeDate(nowIso())).updated(Schema.MEDIA, it.id, "file") }
    db.batch(listOfNotNull(upsert, history?.let { db.prepare(it.sql).bind(*it.args.toTypedArray()) }).toTypedArray()).await()

    return MediaUploadResponse(file, sha256, buffer.byteLength.toLong(), displayKey != null, width, height)
}

/**
 * GET /media/<sha256>/original or /display: the file from R2. Its URL changes with its contents;
 * a public tree's files are cached for good, private ones briefly (an original as long as its
 * link, a display copy a day), so they don't stay in a browser's cache after access ends.
 */
suspend fun handleGetMedia(call: Call, sha256: String, variant: String): Response {
    if (!isValidSha256(sha256) || variant !in setOf(MEDIA_ORIGINAL, MEDIA_DISPLAY)) notFound()
    requireMediaReader(call, sha256, variant)
    val row = requireDb(call.env)
        .prepare("SELECT file, r2_key, display_key, content_type FROM $MEDIA WHERE sha256 = ? ORDER BY id LIMIT 1")
        .bind(sha256).first<MediaRow>().await() ?: notFound("No such file")
    val key = (if (variant == MEDIA_DISPLAY) row.display_key else row.r2_key) ?: notFound("No $variant copy of this file")
    val stored = requireMedia(call.env).get(key).await() ?: notFound("The $variant copy is not in storage ($key)")
    val contentType = if (variant == MEDIA_DISPLAY) "image/webp" else row.content_type ?: CONTENT_TYPE_UNKNOWN
    val original = row.file.substringAfterLast('/').substringAfterLast('\\')
    val name = if (variant == MEDIA_DISPLAY) original.substringBeforeLast('.') + ".webp" else original
    return fileResponse(stored.body.unsafeCast<web.http.BodyInit>(), contentType, name, mediaCacheControl(isViewerPublic(call.env), variant))
}

/** How long a browser keeps a media file: a public tree's for good, else briefly (see handleGetMedia) */
fun mediaCacheControl(isPublic: Boolean, variant: String): String = when {
    isPublic -> "public, max-age=31536000, immutable"
    variant == MEDIA_DISPLAY -> "private, max-age=$DISPLAY_CACHE_SECONDS"
    else -> "private, max-age=$MEDIA_LINK_SECONDS"
}

/**
 * A display copy: a user with VIEW_MEDIA (the app sends the token). An original also with a
 * short-lived link (opened in the browser, which cannot send the token).
 */
private suspend fun requireMediaReader(call: Call, sha256: String, variant: String) {
    if (isViewerPublic(call.env)) return
    if (variant == MEDIA_ORIGINAL && call.url.searchParams.get(MEDIA_LINK_SIGNATURE_PARAMETER) != null) {
        if (!hasValidMediaLink(call, sha256)) {
            throw ServiceException(ERROR_CODE_MEDIA_LINK, "This link has expired: open the original again from Aitona", 403)
        }
        return
    }
    requireReader(call, Permission.VIEW_MEDIA)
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

/** The largest media file in bytes: the MAX_MEDIA_BYTES var, else the default of the core. */
internal fun maxMediaBytes(env: Env): Long = env.MAX_MEDIA_BYTES?.takeIf { it > 0 }?.toLong() ?: MAX_MEDIA_BYTES

private fun tooLarge(max: Long): Nothing = throw ServiceException(ERROR_CODE_GENERAL, "File larger than $max bytes", 413)

private fun notFound(message: String = "Not found"): Nothing = throw ServiceException(ERROR_CODE_GENERAL, message, 404)
