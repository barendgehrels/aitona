package org.barend.aitona.info

import kotlinx.coroutines.await
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requireReader
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_GENERAL
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.nowSeconds
import org.barend.aitona.foundation.requireMedia
import web.http.Response

// The information of the family is in R2 (see core, InfoInterface.kt): tree-info.md, and
// tree-info-<language>.md over it. Only the file of the language is read, else the English one.

/** How long a worker keeps a file it read: an edited file shows within this, without a deploy */
private const val TREE_INFO_CACHE_SECONDS = 300

private class CachedFile(val at: Long, val text: String?)

private val cache = mutableMapOf<String, CachedFile>()

/** The file [key] of R2 as text; null when it isn't there; a ServiceException when it is too large */
private suspend fun readFile(call: Call, key: String): String? {
    val now = nowSeconds()
    cache[key]?.takeIf { now - it.at < TREE_INFO_CACHE_SECONDS }?.let { return it.text }
    val stored = requireMedia(call.env).get(key).await()
    val text = stored?.text()?.await()
    if (text != null && text.length > MAX_TREE_INFO_LENGTH) {
        console.error("$key is longer than $MAX_TREE_INFO_LENGTH characters, not served")
        throw ServiceException(ERROR_CODE_GENERAL, "The information of the family is too large", 500)
    }
    cache[key] = CachedFile(now, text)
    return text
}

/**
 * POST /tree-info: the information in the language of the body, else the English one; empty when
 * there is no English file either. An older app sends no body: English.
 */
suspend fun handleTreeInfo(call: Call): Response {
    requireReader(call, Permission.VIEW)
    val hasBody = call.request.headers.get("Content-Type")?.startsWith("application/json") == true
    val request = if (hasBody) call.decodeBody<TreeInfoRequest>() else TreeInfoRequest()
    val key = treeInfoKey(request.language)
    val own = if (key != TREE_INFO_KEY) readFile(call, key) else null
    return jsonResponse(TreeInfoResponse(own ?: readFile(call, TREE_INFO_KEY).orEmpty()))
}
