package org.barend.aitona.cloudflare

import kotlin.js.Json
import kotlin.js.Promise

// Cloudflare R2, only what the service uses: https://developers.cloudflare.com/r2/api/workers/workers-api-reference/

external interface R2Bucket {
    /** [value]: an ArrayBuffer, a typed array, a string or a ReadableStream. [options]: { httpMetadata: { contentType } } */
    fun put(key: String, value: Any, options: Json = definedExternally): Promise<R2Object>

    /** Null when there is no such object */
    fun get(key: String): Promise<R2ObjectBody?>

    /** The object without its body; null when there is no such object */
    fun head(key: String): Promise<R2Object?>
}

external interface R2Object {
    val key: String
    val size: Double
}

external interface R2ObjectBody : R2Object {
    /** A ReadableStream */
    val body: dynamic

    /** The whole body as text; once, as the body */
    fun text(): Promise<String>
}
