package org.barend.aitona.person

import kotlinx.coroutines.await
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requirePermission
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_EDIT_CONFLICT
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.importer.PersonQuery
import org.barend.aitona.importer.Table
import org.barend.aitona.importer.Schema as S
import web.http.Response

/** POST /person/note with core's NoteRequest, for a user with EDIT: a new note, or a change of one */
suspend fun handleSaveNote(call: Call): Response {
    requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<NoteRequest>()
    val db = requireDb(call.env)
    saveNote(db, request, changeDate(nowIso()))
    return personResponse(db, request.individual)
}

/** POST /person/note/delete with core's DeleteNoteRequest, for a user with EDIT */
suspend fun handleDeleteNote(call: Call): Response {
    requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<DeleteNoteRequest>()
    val db = requireDb(call.env)
    deleteNote(db, request, changeDate(nowIso()))
    return personResponse(db, request.individual)
}

private fun conflict(): Nothing =
    throw ServiceException(ERROR_CODE_EDIT_CONFLICT, "The note was changed meanwhile: reload the individual", 409)

/** Who [note] belongs to: [individual] or one of [families]; a 409 when neither (deleted, or of someone else) */
private suspend fun noteOwnerOf(db: D1Database, note: Int, individual: Int, families: List<Int>): Owner {
    if (ids(db, "SELECT note_id AS id FROM ${S.LINK_INDI_NOTE.name} WHERE indi_id = ? AND note_id = ?", individual, note).isNotEmpty()) {
        return Owner(individual, null)
    }
    val family = ids(db, "SELECT fam_id AS id FROM ${S.LINK_FAM_NOTE.name} WHERE note_id = ?", note).firstOrNull { it in families }
        ?: conflict()
    return Owner(individual, family)
}

internal suspend fun saveNote(db: D1Database, request: NoteRequest, changed: String) {
    val edit = request.note
    val families = partnerFamilies(db, request.individual)
    val id = edit.id
    val family = edit.family
    val owner = when {
        id != null -> noteOwnerOf(db, id, request.individual, families)
        family != null -> if (family in families) Owner(request.individual, family) else conflict()
        else -> Owner(request.individual, null)
    }
    noteProblem(edit)?.let { badRequest(it.english) }
    run(db, noteStatements(owner, id, normalizedNoteText(edit.text), changed))
}

internal suspend fun deleteNote(db: D1Database, request: DeleteNoteRequest, changed: String) {
    val families = partnerFamilies(db, request.individual)
    val owner = noteOwnerOf(db, request.note, request.individual, families)
    run(db, noteUnlinkStatements(owner, request.note, changed))
}

private suspend fun run(db: D1Database, statements: List<SqlStatement>) {
    db.batch(statements.map { db.prepare(it.sql).bind(*it.args.toTypedArray()) }.toTypedArray()).await()
}

/** Inserts a new note ([id] null) with its link to [owner], or changes the text of one (its type stays) */
internal fun noteStatements(owner: Owner, id: Int?, text: String, changed: String): List<SqlStatement> {
    if (id != null) {
        return listOf(
            SqlStatement("UPDATE ${S.NOTE.name} SET gcNote = ?, gcCHAN = ? WHERE id = ?", listOf(text, changed, id)),
            ownerChange(owner, changed),
        )
    }
    val newNote = "(SELECT max(id) FROM ${S.NOTE.name})"
    val link = if (owner.family != null) {
        SqlStatement("INSERT INTO ${S.LINK_FAM_NOTE.name} (fam_id, note_id) VALUES (?, $newNote)", listOf(owner.family))
    } else {
        SqlStatement("INSERT INTO ${S.LINK_INDI_NOTE.name} (indi_id, note_id) VALUES (?, $newNote)", listOf(owner.individual))
    }
    return listOf(
        SqlStatement("INSERT INTO ${S.NOTE.name} (gcNote, notetype, gcCHAN) VALUES (?, '', ?)", listOf(text, changed)),
        link,
        ownerChange(owner, changed),
    )
}

/** Unlinks a note from [owner]; when nothing else uses it, it goes, with its citations */
internal fun noteUnlinkStatements(owner: Owner, id: Int, changed: String): List<SqlStatement> {
    val unlink = if (owner.family != null) {
        SqlStatement("DELETE FROM ${S.LINK_FAM_NOTE.name} WHERE fam_id = ? AND note_id = ?", listOf(owner.family, id))
    } else {
        SqlStatement("DELETE FROM ${S.LINK_INDI_NOTE.name} WHERE indi_id = ? AND note_id = ?", listOf(owner.individual, id))
    }
    val onlyThisUse = "SELECT n.id FROM ${S.NOTE.name} n WHERE n.id = ? AND (${PersonQuery.noteUses("n.id")}) = 1"
    return noteDeleteStatements(onlyThisUse, listOf(id)) + unlink + ownerChange(owner, changed)
}

/**
 * The ids of the notes linked through [link] to the owner `[ownerColumn] = ?`, that nothing else
 * uses: they can go with their owner. For [noteDeleteStatements].
 */
internal fun onlyUsedBy(link: Table, ownerColumn: String): String =
    "SELECT l.note_id FROM ${link.name} l WHERE l.$ownerColumn = ? AND (${PersonQuery.noteUses("l.note_id")}) = 1"

/**
 * Deletes the notes of the query [notes] (with [args]); the database deletes their links, their
 * citations and reference numbers. The query must not need the links of the owners: they go too.
 */
internal fun noteDeleteStatements(notes: String, args: List<Any?>): List<SqlStatement> =
    listOf(SqlStatement("DELETE FROM ${S.NOTE.name} WHERE id IN ($notes)", args))
