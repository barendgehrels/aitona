package org.barend.aitona.tree

import kotlinx.coroutines.await
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requireReader
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_GENERAL
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.foundation.textResponse
import org.barend.aitona.importer.TreeQuery
import web.http.Response

/** One row of TreeQuery: the whole tree as JSON text. */
private external interface TreeRow {
    val tree: String?
}

/**
 * POST /tree: the index of the whole family tree (core's TreeResponse).
 * SQLite builds the JSON; it is passed on as it is, without decoding and encoding it again.
 * For a user with VIEW.
 */
suspend fun handleTree(call: Call): Response {
    requireReader(call, Permission.VIEW)
    val row = requireDb(call.env).prepare(TreeQuery.SQL).first<TreeRow>().await()
    val json = row?.tree ?: throw ServiceException(ERROR_CODE_GENERAL, "No tree", 500)
    return textResponse(json, "application/json")
}
