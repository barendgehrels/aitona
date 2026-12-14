package org.barend.aitona.tree

import kotlinx.coroutines.await
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requireReader
import org.barend.aitona.account.requireUser
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_GENERAL
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.isViewerPublic
import org.barend.aitona.foundation.nowMillis
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.foundation.requireWithinCallerLimit
import org.barend.aitona.foundation.textResponse
import org.barend.aitona.importer.TreeQuery
import web.http.Response

/** One row of TreeQuery: the whole tree as JSON text. */
private external interface TreeRow {
    val tree: String?
}

/** How long a public tree is kept in the isolate for visitors without a login */
const val PUBLIC_TREE_CACHE_MILLIS = 60_000.0

/** The tree last read for a visitor without a login, and when */
private var publicTree: Pair<Double, String>? = null

/**
 * POST /tree: the index of the whole family tree (core's TreeResponse).
 * SQLite builds the JSON; it is passed on as it is, without decoding and encoding it again.
 * For a user with VIEW. A public tree's visitors without a login get the tree of at most a
 * minute ago: it reads every row, and anyone can ask for it. Logged-in users (the Studio after
 * an edit) always get the current one.
 */
suspend fun handleTree(call: Call): Response {
    requireReader(call, Permission.VIEW)
    // A public tree needs no login, but whoever sends a token is checked: the Studio after an edit
    if (isViewerPublic(call.env) && call.token != null) requireUser(call)
    requireWithinCallerLimit(call, call.env.READ_LIMITER, "READ_LIMITER", "tree")
    val now = nowMillis()
    val cached = publicTree?.takeIf { call.user == null && isFresh(it.first, now) }?.second
    val json = cached ?: readTree(call).also { if (call.user == null) publicTree = now to it }
    return textResponse(json, "application/json")
}

/** Whether something read at [readAt] can still be given at [now] */
internal fun isFresh(readAt: Double, now: Double): Boolean = now - readAt in 0.0..<PUBLIC_TREE_CACHE_MILLIS

private suspend fun readTree(call: Call): String =
    requireDb(call.env).prepare(TreeQuery.SQL).first<TreeRow>().await()?.tree
        ?: throw ServiceException(ERROR_CODE_GENERAL, "No tree", 500)
