package org.barend.aitona.foundation

import org.khronos.webgl.ArrayBuffer
import kotlinx.coroutines.await
import web.http.Request
import kotlin.js.Promise

// A request's body, never larger than a handler allows. With a Content-Length that is checked
// first, and the body is read at once (Workers stops at that length). Without one (a chunked
// body) it is read as a stream and refused as soon as it gets too large, not after it was
// buffered whole.

private val readCapped: dynamic = js(
    """
    (function (request, max) {
      if (!request.body) return Promise.resolve(new ArrayBuffer(0));
      var reader = request.body.getReader(), chunks = [], total = 0;
      function step() {
        return reader.read().then(function (r) {
          if (r.done) {
            var out = new Uint8Array(total), offset = 0;
            chunks.forEach(function (c) { out.set(c, offset); offset += c.byteLength; });
            return out.buffer;
          }
          total += r.value.byteLength;
          if (total > max) { reader.cancel().catch(function () {}); return null; }
          chunks.push(r.value);
          return step();
        });
      }
      return step();
    })
    """
)

/** The body of [request] as bytes, at most [max]; [tooLarge] when it is larger */
suspend fun readBody(request: Request, max: Long, tooLarge: () -> Nothing): ArrayBuffer {
    val declared = request.headers.get("Content-Length")?.toLongOrNull()
    if (declared != null) {
        if (declared > max) tooLarge()
        val buffer = request.asDynamic().arrayBuffer().unsafeCast<Promise<ArrayBuffer>>().await()
        if (buffer.byteLength.toLong() > max) tooLarge()
        return buffer
    }
    return readCapped(request, max.toDouble()).unsafeCast<Promise<ArrayBuffer?>>().await() ?: tooLarge()
}

/** The body of [request] as UTF-8 text, at most [max] bytes */
suspend fun readBodyText(request: Request, max: Long, tooLarge: () -> Nothing): String {
    val buffer = readBody(request, max, tooLarge)
    return js("new TextDecoder()").decode(buffer).unsafeCast<String>()
}
