package org.barend.aitona.person

import kotlinx.coroutines.await
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requirePermission
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_EDIT_CONFLICT
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.importer.Table
import org.barend.aitona.importer.Schema as S
import web.http.Response

/** POST /sources: all sources, to cite one; for a user with EDIT */
suspend fun handleSources(call: Call): Response {
    requirePermission(call, Permission.EDIT)
    return jsonResponse(SourcesResponse(sourceSummaries(requireDb(call.env))))
}

/** POST /person/citation with core's CitationRequest, for a user with EDIT: a new citation, or a change of one */
suspend fun handleSaveCitation(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<CitationRequest>()
    val db = requireDb(call.env)
    saveCitation(db, request, changeDate(nowIso()), user.id)
    return personResponse(db, request.individual)
}

/** POST /person/citation/delete with core's DeleteCitationRequest, for a user with EDIT */
suspend fun handleDeleteCitation(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<DeleteCitationRequest>()
    val db = requireDb(call.env)
    deleteCitation(db, request, changeDate(nowIso()), user.id)
    return personResponse(db, request.individual)
}

/** POST /person/citation/move with core's MoveCitationRequest, for a user with EDIT */
suspend fun handleMoveCitation(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<MoveCitationRequest>()
    val db = requireDb(call.env)
    moveCitation(db, request, changeDate(nowIso()), user.id)
    return personResponse(db, request.individual)
}

private fun conflict(): Nothing =
    throw ServiceException(ERROR_CODE_EDIT_CONFLICT, "The source was changed meanwhile: reload the individual", 409)

/**
 * Where a citation is linked: [link] with the owner `[ownerColumn] = [ownerId]`; [change] sets
 * the change date of the record it belongs to.
 */
internal data class CitationOwner(val link: Table, val ownerColumn: String, val ownerId: Int, val change: SqlStatement)

/**
 * The owner that a request names: one of [individual]'s names, one of their (or their
 * families') events, one of the notes they see, or else the individual; a 409 when it isn't
 * theirs (anymore).
 */
private suspend fun citationOwner(db: D1Database, individual: Int, name: Int?, event: Int?, note: Int?, changed: String): CitationOwner {
    val families = partnerFamilies(db, individual)
    return when {
        name != null -> {
            if (ids(db, "SELECT id FROM ${S.NAME.name} WHERE id = ? AND indi_id = ?", name, individual).isEmpty()) conflict()
            CitationOwner(S.LINK_NAME_CIT, "name_id", name, ownerChange(Owner(individual, null), changed))
        }
        event != null -> CitationOwner(S.LINK_EVEN_CIT, "even_id", event, ownerChange(eventOwnerOf(db, event, individual, families), changed))
        note != null -> {
            if (!isNoteOf(db, note, individual, families)) conflict()
            CitationOwner(S.LINK_NOTE_CIT, "note_id", note, SqlStatement("UPDATE ${S.NOTE.name} SET gcCHAN = ? WHERE id = ?", listOf(changed, note)))
        }
        else -> CitationOwner(S.LINK_INDI_CIT, "indi_id", individual, ownerChange(Owner(individual, null), changed))
    }
}

/** Whether [individual] sees [note]: theirs, of one of [families], of one of their names or events */
private suspend fun isNoteOf(db: D1Database, note: Int, individual: Int, families: List<Int>): Boolean {
    // The families bound as a JSON array, as everywhere: no SQL built from values
    val familyList = "SELECT value FROM json_each(?3)"
    val events = "SELECT even_id FROM ${S.LINK_INDI_EVEN.name} WHERE indi_id = ?1 " +
        "UNION SELECT even_id FROM ${S.LINK_FAM_EVEN.name} WHERE fam_id IN ($familyList)"
    return ids(
        db,
        "SELECT note_id AS id FROM ${S.LINK_INDI_NOTE.name} WHERE indi_id = ?1 AND note_id = ?2 " +
            "UNION SELECT note_id FROM ${S.LINK_FAM_NOTE.name} WHERE fam_id IN ($familyList) AND note_id = ?2 " +
            "UNION SELECT note_id FROM ${S.LINK_NAME_NOTE.name} WHERE name_id IN (SELECT id FROM ${S.NAME.name} WHERE indi_id = ?1) AND note_id = ?2 " +
            "UNION SELECT note_id FROM ${S.LINK_EVEN_NOTE.name} WHERE even_id IN ($events) AND note_id = ?2",
        individual, note, families.joinToString(",", "[", "]"),
    ).isNotEmpty()
}

private suspend fun isLinked(db: D1Database, owner: CitationOwner, citation: Int): Boolean =
    ids(db, "SELECT cit_id AS id FROM ${owner.link.name} WHERE ${owner.ownerColumn} = ? AND cit_id = ?", owner.ownerId, citation).isNotEmpty()

private external interface CitationRow {
    val gcPAGE: String?
    val gcQUAY: String?
    val gcEVEN: String?
    val gcROLE: String?
}

internal suspend fun saveCitation(db: D1Database, request: CitationRequest, changed: String, userId: Int? = null) {
    val edit = request.citation
    val owner = citationOwner(db, request.individual, edit.name, edit.event, edit.note, changed)
    citationProblem(edit)?.let { badRequest(it.english) }
    val id = edit.id
    if (id != null && !isLinked(db, owner, id)) conflict()
    if (id == null && ids(db, "SELECT id FROM ${S.SOUR.name} WHERE id = ?", edit.source).isEmpty()) conflict()
    val page = edit.page.trim().ifEmpty { null }
    val quality = edit.quality.trim().ifEmpty { null }
    val eventType = edit.eventType.trim().ifEmpty { null }
    val role = edit.role.trim().ifEmpty { null }
    val history = History(userId, changed)
    val historyRow = if (id == null) {
        history.inserted(
            S.CIT,
            changedFields("source" to true, "page" to (page != null), "quality" to (quality != null), "event" to (eventType != null), "role" to (role != null)),
        )
    } else {
        val old = db.prepare("SELECT gcPAGE, gcQUAY, gcEVEN, gcROLE FROM ${S.CIT.name} WHERE id = ?").bind(id).first<CitationRow>().await()
        changedFields(
            "page" to (old?.gcPAGE.orNone() != page), "quality" to (old?.gcQUAY.orNone() != quality),
            "event" to (old?.gcEVEN.orNone() != eventType), "role" to (old?.gcROLE.orNone() != role),
        )?.let { history.updated(S.CIT, id, it) }
    }
    run(db, citationStatements(owner, id, edit, changed) + listOfNotNull(historyRow))
}

internal suspend fun deleteCitation(db: D1Database, request: DeleteCitationRequest, changed: String, userId: Int? = null) {
    val owner = citationOwner(db, request.individual, request.name, request.event, request.note, changed)
    if (!isLinked(db, owner, request.citation)) conflict()
    // The link goes; a trigger deletes the citation, and its notes that nothing else uses go after it
    run(
        db,
        listOf(SqlStatement("DELETE FROM ${owner.link.name} WHERE ${owner.ownerColumn} = ? AND cit_id = ?", listOf(owner.ownerId, request.citation))) +
            unusedStatements() + owner.change + History(userId, changed).deleted(S.CIT, request.citation),
    )
}

private external interface CitationLinkRow {
    val id: Int
    val cit_id: Int
}

internal suspend fun moveCitation(db: D1Database, request: MoveCitationRequest, changed: String, userId: Int? = null) {
    val owner = citationOwner(db, request.individual, request.name, request.event, request.note, changed)
    if (!isLinked(db, owner, request.citation)) conflict()
    val links = db.prepare(
        "SELECT id, cit_id FROM ${owner.link.name} WHERE ${owner.ownerColumn} = ? ORDER BY seq IS NULL, seq, id",
    ).bind(owner.ownerId).all<CitationLinkRow>().await().results.map { it.id to it.cit_id }
    val statements = linkMoveStatements(owner.link, links, request.citation, request.up)
    if (statements.isNotEmpty()) run(db, statements + owner.change + History(userId, changed).updated(S.CIT, request.citation, "order"))
}

/** Inserts a new citation ([id] null) of the source of [edit], linked last; or changes page, quality, event and role of one */
internal fun citationStatements(owner: CitationOwner, id: Int?, edit: CitationEdit, changed: String): List<SqlStatement> {
    val page = edit.page.trim().ifEmpty { null }
    val quality = edit.quality.trim().ifEmpty { null }
    val eventType = edit.eventType.trim().ifEmpty { null }
    val role = edit.role.trim().ifEmpty { null }
    if (id != null) {
        return listOf(
            SqlStatement(
                "UPDATE ${S.CIT.name} SET gcPAGE = ?, gcQUAY = ?, gcEVEN = ?, gcROLE = ?, gcCHAN = ? WHERE id = ?",
                listOf(page, quality, eventType, role, changed, id),
            ),
            owner.change,
        )
    }
    val last = "(SELECT coalesce(max(seq), 0) + 1 FROM ${owner.link.name} WHERE ${owner.ownerColumn} = ?)"
    return listOf(
        SqlStatement(
            "INSERT INTO ${S.CIT.name} (sour_id, gcPAGE, gcQUAY, gcEVEN, gcROLE, gcCHAN) VALUES (?, ?, ?, ?, ?, ?)",
            listOf(edit.source, page, quality, eventType, role, changed),
        ),
        SqlStatement(
            "INSERT INTO ${owner.link.name} (${owner.ownerColumn}, cit_id, seq) VALUES (?, (SELECT max(id) FROM ${S.CIT.name}), $last)",
            listOf(owner.ownerId, owner.ownerId),
        ),
        owner.change,
    )
}

private suspend fun run(db: D1Database, statements: List<SqlStatement>) {
    db.batch(statements.map { db.prepare(it.sql).bind(*it.args.toTypedArray()) }.toTypedArray()).await()
}
