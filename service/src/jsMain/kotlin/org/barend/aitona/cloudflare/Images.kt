package org.barend.aitona.cloudflare

import kotlin.js.Json
import kotlin.js.Promise

// Cloudflare Images, as a binding (as in map-bounds): https://developers.cloudflare.com/images/transform-images/bindings/
// The transformation runs outside the worker, so it does not count against the worker's CPU time.

external interface ImagesBinding {
    /** [stream]: a ReadableStream of the image */
    fun input(stream: dynamic): ImageTransformer

    /** Format, size and dimensions, without transforming */
    fun info(stream: dynamic): Promise<ImageInfo>
}

external interface ImageTransformer {
    /** For example { width: 1024, height: 1024, fit: "scale-down" } */
    fun transform(transform: Json): ImageTransformer

    /** For example { format: "image/webp", quality: 80 } */
    fun output(options: Json): Promise<ImageTransformationResult>
}

external interface ImageTransformationResult {
    /** A web Response; dynamic, so its body can go to R2 as it is */
    fun response(): dynamic
}

external interface ImageInfo {
    val format: String?
    val fileSize: Double?
    val width: Int?
    val height: Int?
}
