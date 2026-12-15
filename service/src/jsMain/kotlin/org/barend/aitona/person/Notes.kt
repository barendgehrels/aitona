package org.barend.aitona.person

import kotlinx.coroutines.await
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requirePermission
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_EDIT_CONFLICT
import org.barend.aitona.foundation.MAX_JSON_BODY_LENGTH
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.importer.COLUMN_USE_IN
import org.barend.aitona.importer.PersonQuery
import org.barend.aitona.importer.Table
import org.barend.aitona.importer.Schema as S
import web.http.Response

/** A note of MAX_NOTE_LENGTH characters as JSON: up to 4 bytes per character in UTF-8, besides the rest */
private const val MAX_NOTE_BODY_LENGTH = 4 * MAX_NOTE_LENGTH + MAX_JSON_BODY_LENGTH

/** POST /person/note with core's NoteRequest, for a user with EDIT: a new note, or a change of one */
suspend fun handleSaveNote(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<NoteRequest>(MAX_NOTE_BODY_LENGTH)
    val db = requireDb(call.env)
    saveNote(db, request, changeDate(nowIso()), user.id)
    return personResponse(db, request.individual)
}

/** POST /person/note/delete with core's DeleteNoteRequest, for a user with EDIT */
suspend fun handleDeleteNote(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<DeleteNoteRequest>()
    val db = requireDb(call.env)
    deleteNote(db, request, changeDate(nowIso()), user.id)
    return personResponse(db, request.individual)
}

/** POST /person/note/move with core's MoveNoteRequest, for a user with EDIT */
suspend fun handleMoveNote(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<MoveNoteRequest>()
    val db = requireDb(call.env)
    moveNote(db, request, changeDate(nowIso()), user.id)
    return personResponse(db, request.individual)
}

private fun conflict(): Nothing =
    throw ServiceException(ERROR_CODE_EDIT_CONFLICT, "The note was changed meanwhile: reload the individual", 409)

/**
 * Where a note is linked: [link] with the owner `[ownerColumn] = [ownerId]`; [record] is the
 * individual or family whose change date changes.
 */
/** The owner columns of the note links, as a history row names them */
private val OWNER_NAMES = mapOf("indi_id" to "individual", "fam_id" to "family", "name_id" to "name", "even_id" to "event", "obje_id" to "media")

internal data class NoteOwner(val link: Table, val ownerColumn: String, val ownerId: Int, val record: Owner)

/**
 * The owner that a request names: one of [individual]'s names, one of their (or [families]')
 * events, one of [families], or else the individual; a 409 when it isn't theirs (anymore).
 */
private suspend fun requestedOwner(db: D1Database, individual: Int, families: List<Int>, family: Int?, name: Int?, event: Int?, media: Int? = null): NoteOwner =
    when {
        name != null -> {
            if (ids(db, "SELECT id FROM ${S.NAME.name} WHERE id = ? AND indi_id = ?", name, individual).isEmpty()) conflict()
            NoteOwner(S.LINK_NAME_NOTE, "name_id", name, Owner(individual, null))
        }
        event != null -> NoteOwner(S.LINK_EVEN_NOTE, "even_id", event, eventOwnerOf(db, event, individual, families))
        media != null -> {
            if (ids(db, "SELECT obje_id AS id FROM ${S.LINK_INDI_OBJE.name} WHERE indi_id = ? AND obje_id = ?", individual, media).isEmpty()) conflict()
            NoteOwner(S.LINK_OBJE_NOTE, "obje_id", media, Owner(individual, null))
        }
        family != null -> {
            if (family !in families) conflict()
            NoteOwner(S.LINK_FAM_NOTE, "fam_id", family, Owner(individual, family))
        }
        else -> NoteOwner(S.LINK_INDI_NOTE, "indi_id", individual, Owner(individual, null))
    }

/**
 * The owner of the stored [note]: the one the request names, which must link it. A request that
 * names nothing (an app of before) also finds a family note.
 */
private suspend fun ownerOfNote(db: D1Database, note: Int, individual: Int, families: List<Int>, family: Int?, name: Int?, event: Int?, media: Int? = null): NoteOwner {
    val owner = requestedOwner(db, individual, families, family, name, event, media)
    if (isLinked(db, owner, note)) return owner
    if (family == null && name == null && event == null && media == null) {
        val linkedFamily = ids(db, "SELECT fam_id AS id FROM ${S.LINK_FAM_NOTE.name} WHERE note_id = ?", note).firstOrNull { it in families }
        if (linkedFamily != null) return NoteOwner(S.LINK_FAM_NOTE, "fam_id", linkedFamily, Owner(individual, linkedFamily))
    }
    conflict()
}

private suspend fun isLinked(db: D1Database, owner: NoteOwner, note: Int): Boolean =
    ids(db, "SELECT note_id AS id FROM ${owner.link.name} WHERE ${owner.ownerColumn} = ? AND note_id = ?", owner.ownerId, note).isNotEmpty()

private external interface NoteRow {
    val gcNote: String?
    val use_in: String?
}

internal suspend fun saveNote(db: D1Database, request: NoteRequest, changed: String, userId: Int? = null) {
    val edit = request.note
    val families = partnerFamilies(db, request.individual)
    val id = edit.id
    val owner = if (id != null) ownerOfNote(db, id, request.individual, families, edit.family, edit.name, edit.event, edit.media)
    else requestedOwner(db, request.individual, families, edit.family, edit.name, edit.event, edit.media)
    noteProblem(edit)?.let { badRequest(it.english) }
    val text = normalizedNoteText(edit.text)
    val useIn = useInStatement(S.NOTE, id, edit.useIn)
    val history = History(userId, changed)
    val historyRow = if (id == null) {
        history.inserted(S.NOTE, changedFields("text" to true, COLUMN_USE_IN to (useIn != null)))
    } else {
        val old = db.prepare("SELECT gcNote, $COLUMN_USE_IN FROM ${S.NOTE.name} WHERE id = ?").bind(id).first<NoteRow>().await()
        val useInChanged = edit.useIn != null && formatUseIn(parseUseIn(edit.useIn.orEmpty())) != old?.use_in?.let { formatUseIn(parseUseIn(it)) }.orEmpty()
        changedFields("text" to (old?.gcNote.orEmpty() != text), COLUMN_USE_IN to useInChanged)?.let { history.updated(S.NOTE, id, it) }
    }
    run(db, noteStatements(owner, id, text, changed) + listOfNotNull(useIn, historyRow))
}

internal suspend fun deleteNote(db: D1Database, request: DeleteNoteRequest, changed: String, userId: Int? = null) {
    val families = partnerFamilies(db, request.individual)
    val owner = ownerOfNote(db, request.note, request.individual, families, request.family, request.name, request.event, request.media)
    // The link goes; the note only when nothing else uses it (a shared note stays)
    val detail = "link to ${OWNER_NAMES[owner.ownerColumn] ?: owner.ownerColumn} ${owner.ownerId}"
    run(db, noteUnlinkStatements(owner, request.note, changed) + History(userId, changed).deleted(S.NOTE, request.note, detail))
}

private external interface NoteLinkRow {
    val id: Int
    val note_id: Int
}

internal suspend fun moveNote(db: D1Database, request: MoveNoteRequest, changed: String, userId: Int? = null) {
    val families = partnerFamilies(db, request.individual)
    val owner = ownerOfNote(db, request.note, request.individual, families, request.family, request.name, request.event, request.media)
    val links = db.prepare(
        "SELECT id, note_id FROM ${owner.link.name} WHERE ${owner.ownerColumn} = ? ORDER BY seq IS NULL, seq, id",
    ).bind(owner.ownerId).all<NoteLinkRow>().await().results.map { it.id to it.note_id }
    val statements = noteMoveStatements(owner, links, request.note, request.up, changed)
    if (statements.isNotEmpty()) run(db, statements + History(userId, changed).updated(S.NOTE, request.note, "order"))
}

/**
 * Moves the link of [note] one place among [links] (link id to note id, in their order) and
 * numbers them all from 1; nothing when it is first (or last) already.
 */
internal fun noteMoveStatements(owner: NoteOwner, links: List<Pair<Int, Int>>, note: Int, up: Boolean, changed: String): List<SqlStatement> {
    val statements = linkMoveStatements(owner.link, links, note, up)
    return if (statements.isEmpty()) statements else statements + ownerChange(owner.record, changed)
}

/**
 * Moves the link of [item] one place among [links] of [table] (link id to item id, in their
 * order) and numbers them all from 1 (seq); nothing when it is first (or last) already.
 */
internal fun linkMoveStatements(table: Table, links: List<Pair<Int, Int>>, item: Int, up: Boolean): List<SqlStatement> {
    val from = links.indexOfFirst { it.second == item }
    val to = if (up) from - 1 else from + 1
    if (from < 0 || to !in links.indices) return emptyList()
    val moved = links.toMutableList().apply { add(to, removeAt(from)) }
    return moved.mapIndexed { index, (link, _) ->
        SqlStatement("UPDATE ${table.name} SET seq = ? WHERE id = ?", listOf(index + 1, link))
    }
}

private suspend fun run(db: D1Database, statements: List<SqlStatement>) {
    db.batch(statements.map { db.prepare(it.sql).bind(*it.args.toTypedArray()) }.toTypedArray()).await()
}

/** Inserts a new note ([id] null) with its link to [owner], last; or changes the text of one (its type stays) */
internal fun noteStatements(owner: NoteOwner, id: Int?, text: String, changed: String): List<SqlStatement> {
    if (id != null) {
        return listOf(
            SqlStatement("UPDATE ${S.NOTE.name} SET gcNote = ?, gcCHAN = ? WHERE id = ?", listOf(text, changed, id)),
            ownerChange(owner.record, changed),
        )
    }
    val newNote = "(SELECT max(id) FROM ${S.NOTE.name})"
    val last = "(SELECT coalesce(max(seq), 0) + 1 FROM ${owner.link.name} WHERE ${owner.ownerColumn} = ?)"
    return listOf(
        SqlStatement("INSERT INTO ${S.NOTE.name} (gcNote, notetype, gcCHAN) VALUES (?, '', ?)", listOf(text, changed)),
        SqlStatement(
            "INSERT INTO ${owner.link.name} (${owner.ownerColumn}, note_id, seq) VALUES (?, $newNote, $last)",
            listOf(owner.ownerId, owner.ownerId),
        ),
        ownerChange(owner.record, changed),
    )
}

/** Unlinks a note from [owner]; when nothing else uses it, it goes, with its citations */
internal fun noteUnlinkStatements(owner: NoteOwner, id: Int, changed: String): List<SqlStatement> {
    val unlink = SqlStatement(
        "DELETE FROM ${owner.link.name} WHERE ${owner.ownerColumn} = ? AND note_id = ?",
        listOf(owner.ownerId, id),
    )
    val onlyThisUse = "SELECT n.id FROM ${S.NOTE.name} n WHERE n.id = ? AND (${PersonQuery.noteUses("n.id")}) = 1"
    return noteDeleteStatements(onlyThisUse, listOf(id)) + unlink + ownerChange(owner.record, changed)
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
