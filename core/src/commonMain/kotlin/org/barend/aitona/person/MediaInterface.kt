package org.barend.aitona.person

import kotlinx.serialization.Serializable

// The media files (the OBJE files of the GEDCOM file, later also other documents), in R2.
//   POST /media/missing   which of these files must be uploaded (new, or changed)
//   POST /media?file=...  upload one file: the bytes as the body, its type as Content-Type
//   GET  /media/<sha256>/original, GET /media/<sha256>/display (an image, as WebP)
// The first two need the import token, as POST /import.

/** The query parameter of POST /media: the path, as gc_OBJE.gcFILE writes it */
const val MEDIA_FILE_PARAMETER = "file"

const val MEDIA_ORIGINAL = "original"
const val MEDIA_DISPLAY = "display"

/** The longest side of the display copy of an image */
const val MEDIA_DISPLAY_SIZE = 1024

/**
 * The largest media file (a big photo). Larger is refused: an upload costs R2 storage and
 * bandwidth, and a limit keeps one upload from being costly. (Cloudflare refuses bodies over 100 MB.)
 */
const val MAX_MEDIA_BYTES = 4L * 1024 * 1024

@Serializable
data class MediaFile(val file: String, val sha256: String)

@Serializable
data class MissingMediaRequest(val files: List<MediaFile>)

/** The files of the request that are not stored, or stored with another sha256 */
@Serializable
data class MissingMediaResponse(val missing: List<String>)

@Serializable
data class MediaUploadResponse(
    val file: String,
    val sha256: String,
    val byteCount: Long,
    /** False for a document, or an image that Cloudflare Images could not read */
    val display: Boolean,
    val width: Int? = null,
    val height: Int? = null,
)

/** A sha256 as the service writes it: 64 lowercase hex digits */
fun isValidSha256(value: String): Boolean = value.length == 64 && value.all { it in '0'..'9' || it in 'a'..'f' }

private val CONTENT_TYPES = mapOf(
    "jpg" to "image/jpeg", "jpeg" to "image/jpeg", "png" to "image/png", "gif" to "image/gif",
    "webp" to "image/webp", "heic" to "image/heic", "heif" to "image/heif", "avif" to "image/avif",
    "bmp" to "image/bmp", "tif" to "image/tiff", "tiff" to "image/tiff", "svg" to "image/svg+xml",
    "pdf" to "application/pdf", "txt" to "text/plain", "htm" to "text/html", "html" to "text/html",
    "doc" to "application/msword", "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
    "mp3" to "audio/mpeg", "wav" to "audio/wav", "mp4" to "video/mp4", "avi" to "video/x-msvideo",
)

/**
 * The content type of a media file, by the extension of its path (Windows or Unix), else by the
 * GEDCOM FORM ("jpg"); application/octet-stream when neither is known.
 */
fun contentTypeOf(file: String, form: String? = null): String {
    val name = file.substringAfterLast('/').substringAfterLast('\\')
    val extension = name.substringAfterLast('.', "").lowercase()
    return CONTENT_TYPES[extension] ?: form?.lowercase()?.trim()?.let { CONTENT_TYPES[it] } ?: "application/octet-stream"
}

const val CONTENT_TYPE_UNKNOWN = "application/octet-stream"

// The types the service serves as they are. Anything else, above all SVG and HTML (they can
// run a script on the service's origin, which is also the apps' origin), is served as
// application/octet-stream, as a download.
private val SAFE_CONTENT_TYPES = setOf(
    "image/jpeg", "image/png", "image/gif", "image/webp", "image/heic", "image/heif", "image/avif",
    "image/bmp", "image/tiff", "application/pdf", "text/plain", "audio/mpeg", "audio/wav", "video/mp4",
    "video/x-msvideo", "application/msword", "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
)

private fun baseType(contentType: String): String = contentType.substringBefore(';').trim().lowercase()

/** [contentType] when it is safe to serve (with its charset), else application/octet-stream */
fun safeContentType(contentType: String): String =
    if (baseType(contentType) in SAFE_CONTENT_TYPES) contentType.trim() else CONTENT_TYPE_UNKNOWN

/** Shown in the browser (images, PDF, sound, video, plain text); anything else is downloaded */
fun isInlineContentType(contentType: String): Boolean {
    val type = baseType(safeContentType(contentType))
    return type.startsWith("image/") || type.startsWith("audio/") || type.startsWith("video/") ||
        type == "application/pdf" || type == "text/plain"
}

private const val RFC5987_PLAIN = "ABCDEFGHIJKLMNOPQRSTUVWXYZabcdefghijklmnopqrstuvwxyz0123456789!#$&+-.^_`|~"

/**
 * The Content-Disposition of a file named [name]: inline or as a download, with an ASCII name
 * (others replaced by '_') and the name itself in UTF-8 (RFC 6266), so "Łódź.jpg" works too.
 */
fun contentDisposition(name: String, isInline: Boolean): String {
    val ascii = name.map { if (it.code in 0x20..0x7e && it != '"' && it != '\\') it else '_' }.joinToString("")
    val encoded = name.encodeToByteArray().joinToString("") { byte ->
        val char = (byte.toInt() and 0xff).toChar()
        if (char in RFC5987_PLAIN) char.toString() else "%" + (byte.toInt() and 0xff).toString(16).uppercase().padStart(2, '0')
    }
    return "${if (isInline) "inline" else "attachment"}; filename=\"$ascii\"; filename*=UTF-8''$encoded"
}

/** Cloudflare Images can make a display copy of these */
fun canHaveDisplay(contentType: String): Boolean =
    contentType in setOf("image/jpeg", "image/png", "image/gif", "image/webp", "image/heic", "image/heif", "image/avif")

/** How long a link to an original (POST /media/link) is valid. */
const val MEDIA_LINK_SECONDS = 300

const val MEDIA_LINK_EXPIRES_PARAMETER = "expires"
const val MEDIA_LINK_SIGNATURE_PARAMETER = "signature"

/** POST /media/link: a short-lived URL of an original, to open in the browser. */
const val PATH_MEDIA_LINK = "media/link"

@Serializable
data class MediaLinkRequest(val sha256: String)

@Serializable
data class MediaLinkResponse(val url: String)

// The media of an individual in the Studio (a user with EDIT), one at a time:
//   POST /person/media?individual=12&name=opa.jpg&title=...  a new file (needs UPLOAD_MEDIA too):
//        the bytes as the body, its type as Content-Type
//   POST /person/media/change   with ChangeMediaRequest: another title or date
//   POST /person/media/delete   with DeleteMediaRequest: no longer linked to the individual
//   POST /person/media/arrow    with MediaArrowRequest: the arrow to someone on an image
//   POST /person/media/person   with MediaPersonRequest: someone else on the image (shares it), or no longer
//   POST /person/media/portrait with MediaPortraitRequest: the individual's portrait, or no longer
// The answer is the individual's new PersonResponse.

const val PATH_PERSON_MEDIA = "person/media"
const val PATH_PERSON_MEDIA_CHANGE = "person/media/change"
const val PATH_PERSON_MEDIA_DELETE = "person/media/delete"
const val PATH_PERSON_MEDIA_ARROW = "person/media/arrow"
const val PATH_PERSON_MEDIA_PERSON = "person/media/person"
const val PATH_PERSON_MEDIA_PORTRAIT = "person/media/portrait"

const val MEDIA_INDIVIDUAL_PARAMETER = "individual"
const val MEDIA_NAME_PARAMETER = "name"
const val MEDIA_TITLE_PARAMETER = "title"
const val MEDIA_DATE_PARAMETER = "date"

const val MAX_MEDIA_TITLE_LENGTH = 500

/**
 * The new title and date of the image. The date is GEDCOM's (as the date field writes it), null for
 * none. Stored as _DATE, a non-standard tag that Legacy Family Tree uses for this.
 */
@Serializable
data class ChangeMediaRequest(val individual: Int, val media: Int, val title: String, val date: String? = null)

@Serializable
data class DeleteMediaRequest(val individual: Int, val media: Int)

/**
 * The arrow on image [media] (shown with [individual]) to [person], who is linked to it too: at
 * [x], [y] (relative, 0..1), or none when they are null.
 */
@Serializable
data class MediaArrowRequest(val individual: Int, val media: Int, val person: Int, val x: Double? = null, val y: Double? = null) {
    val isValid: Boolean get() = (x == null && y == null) || (x != null && y != null && x in 0.0..1.0 && y in 0.0..1.0)
}

/** Links image [media] (shown with [individual]) to [person] as well; with [remove] no longer, with their arrow */
@Serializable
data class MediaPersonRequest(val individual: Int, val media: Int, val person: Int, val remove: Boolean = false)

/**
 * Image [media] is the portrait of [individual], with [crop] (null: the whole image); another
 * portrait of theirs no longer is. With [portrait] false it is no longer their portrait.
 */
@Serializable
data class MediaPortraitRequest(val individual: Int, val media: Int, val portrait: Boolean = true, val crop: Crop? = null) {
    val isValid: Boolean get() = crop?.isValid ?: true
}

private const val MAX_MEDIA_NAME_LENGTH = 120

/** The name of a file without its folders, and without characters that would confuse a path */
fun safeMediaName(name: String): String {
    val last = name.substringAfterLast('/').substringAfterLast('\\').trim()
    val cleaned = last.map { if (it.code < 32 || it in "\"<>|:*?") '_' else it }.joinToString("")
    if (cleaned.isEmpty() || cleaned.all { it == '.' }) return "file"
    if (cleaned.length <= MAX_MEDIA_NAME_LENGTH) return cleaned
    val extension = cleaned.substringAfterLast('.', "").take(10)
    val base = cleaned.take(MAX_MEDIA_NAME_LENGTH - extension.length - 1)
    return if (extension.isEmpty()) cleaned.take(MAX_MEDIA_NAME_LENGTH) else "$base.$extension"
}

/**
 * The path (gc_OBJE.gcFILE) of a file uploaded in the Studio: by its contents, so two different
 * files with the same name never replace each other.
 */
fun uploadedMediaPath(sha256: String, name: String): String = "aitona/${sha256.take(12)}/${safeMediaName(name)}"

/** GEDCOM FORM: the extension in lower case ("jpg"); null without one */
fun mediaForm(name: String): String? =
    safeMediaName(name).substringAfterLast('.', "").lowercase().takeIf { it.isNotEmpty() && it.length <= 10 }

/** The title proposed for a new file: its name without the extension, "opa_1920" → "opa 1920" */
fun proposedMediaTitle(name: String): String =
    safeMediaName(name).let { if ('.' in it) it.substringBeforeLast('.') else it }.replace('_', ' ').trim()
