package org.barend.aitona.foundation

import org.barend.aitona.person.contentDisposition
import org.barend.aitona.person.isInlineContentType
import org.barend.aitona.person.safeContentType
import web.http.BodyInit
import web.http.Response
import web.http.ResponseInit

// The sandbox of a served file: no script, no form, no plugin, even when a browser would treat
// it as a page. A PDF without it: the PDF viewers of browsers don't work in a sandbox.
private const val FILE_CSP =
    "default-src 'none'; img-src 'self' data:; media-src 'self'; style-src 'unsafe-inline'; sandbox"

/**
 * A media file or document from R2, on the apps' own origin: only safe types as they are (an SVG
 * or HTML file as a download, application/octet-stream), never sniffed, and sandboxed.
 */
fun fileResponse(body: BodyInit, contentType: String, name: String, cacheControl: String): Response {
    val served = safeContentType(contentType)
    val headers = headersOf(
        "Content-Type" to served,
        "Content-Disposition" to contentDisposition(name, isInlineContentType(served)),
        "X-Content-Type-Options" to "nosniff",
        "Cache-Control" to cacheControl,
    )
    if (!served.startsWith("application/pdf")) headers.set("Content-Security-Policy", FILE_CSP)
    return Response(body, ResponseInit(headers = headers))
}
