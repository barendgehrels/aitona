package org.barend.aitona.person

import kotlinx.coroutines.await
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requirePermission
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_EDIT_CONFLICT
import org.barend.aitona.foundation.ERROR_CODE_GENERAL
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.importer.Schema as S
import web.http.Response

/**
 * POST /person/names with core's NamesRequest, for a user with EDIT: all names of one individual,
 * in their new order. The answer is the individual's new PersonResponse.
 */
suspend fun handleNames(call: Call): Response {
    requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<NamesRequest>()
    namesProblem(request.names)?.let { throw ServiceException(ERROR_CODE_GENERAL, it.english, 400) }
    val db = requireDb(call.env)
    saveNames(db, request, changeDate(nowIso()))
    return personResponse(db, request.individual)
}

/** "2026-12-06T10:15:00.000Z" as the importer writes gcCHAN: "2026-12-06 10:15:00" */
internal fun changeDate(iso: String): String = iso.take(19).replace('T', ' ')

private external interface StoredNameRow {
    val id: Int
    val gcName: String?
    val seq: Int?
}

/** Stores the names of [request] in one transaction; [changed] goes in gcCHAN of what changes. */
internal suspend fun saveNames(db: D1Database, request: NamesRequest, changed: String) {
    db.prepare("SELECT id FROM ${S.INDI.name} WHERE id = ?").bind(request.individual).first<Any>().await()
        ?: throw ServiceException(ERROR_CODE_GENERAL, "No such individual", 404)
    val stored = db.prepare("SELECT id, gcName, seq FROM ${S.NAME.name} WHERE indi_id = ? ORDER BY seq, id")
        .bind(request.individual).all<StoredNameRow>().await().results
        .map { StoredName(it.id, it.gcName.orEmpty(), it.seq ?: 0) }
    val statements = nameStatements(request.individual, stored, request.names, changed)
        ?: throw ServiceException(ERROR_CODE_EDIT_CONFLICT, "The names were changed meanwhile: reload the individual", 409)
    if (statements.isEmpty()) return
    db.batch(statements.map { db.prepare(it.sql).bind(*it.args.toTypedArray()) }.toTypedArray()).await()
}

/** One SQL statement and its parameters */
data class SqlStatement(val sql: String, val args: List<Any?>)

/** A name as it is stored */
data class StoredName(val id: Int, val gedcom: String, val seq: Int)

/**
 * The statements that turn the [stored] names of [individual] into [edits], whose order gives the
 * sequence (1, 2, ...). A name whose parts and place stay the same is not touched; a removed name
 * takes its citations and its notes with it (a note used elsewhere too only loses the link). Null when an edit has an id that is not
 * among the stored names (removed meanwhile, or of another individual).
 */
fun nameStatements(individual: Int, stored: List<StoredName>, edits: List<NameEdit>, changed: String): List<SqlStatement>? {
    val byId = stored.associateBy { it.id }
    if (edits.any { it.id != null && it.id !in byId }) return null
    val kept = edits.mapNotNull { it.id }.toSet()
    val result = mutableListOf<SqlStatement>()
    for (name in stored.filter { it.id !in kept }) {
        // Its notes used nowhere else first; the database deletes its links and citations
        result += noteDeleteStatements(onlyUsedBy(S.LINK_NAME_NOTE, "name_id"), listOf(name.id))
        result += SqlStatement("DELETE FROM ${S.NAME.name} WHERE id = ?", listOf(name.id))
    }
    for ((index, edit) in edits.withIndex()) {
        val seq = index + 1
        val parts = edit.parts()
        val values = listOf(parts.gedcom(), parts.given, parts.surname, parts.plain())
        val old = edit.id?.let { byId.getValue(it) }
        when {
            old == null -> result += SqlStatement(
                "INSERT INTO ${S.NAME.name} (indi_id, code, seq, gcName, gcGIVN, gcSURN, searchname, gcCHAN) " +
                    "VALUES (?, 'NAME', ?, ?, ?, ?, ?, ?)",
                listOf(individual, seq) + values + changed,
            )
            nameParts(old.gedcom) != parts -> result += SqlStatement(
                "UPDATE ${S.NAME.name} SET seq = ?, gcName = ?, gcGIVN = ?, gcSURN = ?, searchname = ?, gcCHAN = ? " +
                    "WHERE id = ? AND indi_id = ?",
                listOf(seq) + values + listOf(changed, old.id, individual),
            )
            old.seq != seq -> result += SqlStatement(
                "UPDATE ${S.NAME.name} SET seq = ? WHERE id = ? AND indi_id = ?",
                listOf(seq, old.id, individual),
            )
        }
    }
    if (result.isNotEmpty()) {
        // GEDCOM keeps one change date per record: the names belong to the individual
        result += SqlStatement("UPDATE ${S.INDI.name} SET gcCHAN = ? WHERE id = ?", listOf(changed, individual))
    }
    return result
}
