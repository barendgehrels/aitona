package org.barend.aitona.foundation

import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.cloudflare.ImagesBinding
import org.barend.aitona.cloudflare.R2Bucket

/** A var or secret that must be there. Its name goes to the log, not to the user. */
fun requireEnv(value: String?, name: String): String {
    if (value.isNullOrBlank()) {
        console.error("Missing var or secret $name")
        throw ServiceException(ERROR_CODE_ENVIRONMENT, "Configuration error", 500)
    }
    return value
}

/** A missing binding is a 503, so a forgotten binding never opens anything. */
fun requireDb(env: Env): D1Database = env.DB ?: run {
    console.error("Missing binding DB")
    throw ServiceException(ERROR_CODE_ENVIRONMENT, "Service unavailable", 503)
}

fun requireMedia(env: Env): R2Bucket = env.MEDIA ?: run {
    console.error("Missing binding MEDIA")
    throw ServiceException(ERROR_CODE_ENVIRONMENT, "Service unavailable", 503)
}

fun requireImages(env: Env): ImagesBinding = env.IMAGES ?: run {
    console.error("Missing binding IMAGES")
    throw ServiceException(ERROR_CODE_ENVIRONMENT, "Service unavailable", 503)
}

/**
 * A showcase: the tree, its details, media, documents and export for anyone, so the Viewer needs
 * no login. Changing the data still needs a user (the Studio). Only for public data.
 */
fun isViewerPublic(env: Env): Boolean = env.VIEWER_PUBLIC == "true"

/** Every text that goes to the database has a maximum length. */
fun requireMaxLength(text: String, maxLength: Int, code: Int = ERROR_CODE_GENERAL) {
    if (text.length > maxLength) throw ServiceException(code, "Input too long", 400)
}
