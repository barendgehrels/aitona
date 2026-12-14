package org.barend.aitona.documents

import kotlinx.coroutines.await
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requireReader
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ENV_MEDIA_LINK_SECRET
import org.barend.aitona.foundation.ERROR_CODE_GENERAL
import org.barend.aitona.foundation.ERROR_CODE_MEDIA_LINK
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.fileResponse
import org.barend.aitona.foundation.isViewerPublic
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.nowSeconds
import org.barend.aitona.foundation.requireEnv
import org.barend.aitona.foundation.requireMedia
import org.barend.aitona.foundation.requireWithinCallerLimit
import org.barend.aitona.foundation.serviceJson
import org.barend.aitona.media.hasValidMediaLink
import org.barend.aitona.media.mediaLinkSignature
import org.barend.aitona.person.MEDIA_LINK_EXPIRES_PARAMETER
import org.barend.aitona.person.MEDIA_LINK_SECONDS
import org.barend.aitona.person.MEDIA_LINK_SIGNATURE_PARAMETER
import web.http.Response

/** What a document's link signs: never a SHA-256, so never the link of a media original */
fun documentLinkSubject(path: String): String = "document:$path"

/** documents/index.json, as it is; without the file an empty index */
private suspend fun readIndex(call: Call): DocumentsIndex {
    val stored = requireMedia(call.env).get(DOCUMENTS_INDEX_KEY).await() ?: return DocumentsIndex()
    val text = stored.text().await()
    return runCatching { serviceJson.decodeFromString<DocumentsIndex>(text) }.getOrElse {
        console.error("$DOCUMENTS_INDEX_KEY is not valid: ${it.message}")
        throw ServiceException(ERROR_CODE_GENERAL, "The list of documents is not valid", 500)
    }
}

/** index.json with the titles of index-<language>.json; without that file, or when it is not valid, index.json */
private suspend fun readTranslatedIndex(call: Call, language: String): DocumentsIndex {
    val index = readIndex(call)
    val key = documentsIndexKey(language) ?: return index
    val stored = requireMedia(call.env).get(key).await() ?: return index
    val translation = runCatching { serviceJson.decodeFromString<DocumentsIndex>(stored.text().await()) }.getOrElse {
        console.error("$key is not valid, $DOCUMENTS_INDEX_KEY is used: ${it.message}")
        return index
    }
    return translatedIndex(index, translation)
}

/**
 * POST /documents: the folders and documents in the language of the body (an older app sends
 * none), as shownIndex gives them.
 */
suspend fun handleDocuments(call: Call): Response {
    requireReader(call, Permission.VIEW)
    val hasBody = call.request.headers.get("Content-Type")?.startsWith("application/json") == true
    val request = if (hasBody) call.decodeBody<DocumentsRequest>() else DocumentsRequest()
    return jsonResponse(shownIndex(readTranslatedIndex(call, request.language)))
}

/** POST /documents/link: a URL of a document in the index, valid for MEDIA_LINK_SECONDS. */
suspend fun handleDocumentLink(call: Call): Response {
    requireReader(call, Permission.VIEW)
    requireWithinCallerLimit(call, call.env.READ_LIMITER, "READ_LIMITER", "link")
    val request = call.decodeBody<DocumentLinkRequest>()
    if (request.path !in documentPaths(shownIndex(readIndex(call)))) notFound()
    val secret = requireEnv(call.env.MEDIA_LINK_SECRET, ENV_MEDIA_LINK_SECRET)
    val expires = nowSeconds() + MEDIA_LINK_SECONDS
    val signature = mediaLinkSignature(secret, documentLinkSubject(request.path), expires)
    val encoded = request.path.split('/').joinToString("/") { encodeUriComponent(it) }
    val url = "${call.url.origin}/$PATH_DOCUMENTS/$encoded" +
        "?$MEDIA_LINK_EXPIRES_PARAMETER=$expires&$MEDIA_LINK_SIGNATURE_PARAMETER=$signature"
    return jsonResponse(DocumentLinkResponse(url))
}

/**
 * GET /documents/<path>: the file from R2, with a link of POST /documents/link (the browser
 * cannot send the token), or for a reader with the token; only files in the index. A file can be
 * replaced under the same name, so it is cached briefly. An HTML document is a download (see
 * fileResponse).
 */
suspend fun handleGetDocument(call: Call, encodedPath: String): Response {
    // Decoded per name: an encoded '/' inside a name stays in that name, and is refused
    val path = runCatching { encodedPath.split('/').joinToString("/") { decodeUriComponent(it) } }.getOrNull() ?: notFound()
    if (!isValidDocumentPath(path) || path.split('/').size != encodedPath.split('/').size) notFound()
    requireDocumentReader(call, path)
    if (path !in documentPaths(shownIndex(readIndex(call)))) notFound()
    val stored = requireMedia(call.env).get("$DOCUMENTS_PREFIX$path").await() ?: notFound()
    val file = path.substringAfterLast('/')
    return fileResponse(stored.body.unsafeCast<web.http.BodyInit>(), documentContentType(file), file, "private, max-age=$MEDIA_LINK_SECONDS")
}

private suspend fun requireDocumentReader(call: Call, path: String) {
    if (isViewerPublic(call.env)) return
    if (call.url.searchParams.get(MEDIA_LINK_SIGNATURE_PARAMETER) != null) {
        if (!hasValidMediaLink(call, documentLinkSubject(path))) {
            throw ServiceException(ERROR_CODE_MEDIA_LINK, "This link has expired: open the document again from Aitona", 403)
        }
        return
    }
    requireReader(call, Permission.VIEW)
}

private fun encodeUriComponent(text: String): String = js("encodeURIComponent")(text).unsafeCast<String>()

private fun decodeUriComponent(text: String): String = js("decodeURIComponent")(text).unsafeCast<String>()

private fun notFound(): Nothing = throw ServiceException(ERROR_CODE_GENERAL, "Not found", 404)
