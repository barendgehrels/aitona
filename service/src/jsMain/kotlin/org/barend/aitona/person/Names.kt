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
import org.barend.aitona.importer.COLUMN_IS_WRONG
import org.barend.aitona.importer.COLUMN_USE_IN
import org.barend.aitona.importer.Table
import org.barend.aitona.importer.Schema as S
import web.http.Response

/**
 * POST /person/names with core's NamesRequest, for a user with EDIT: all names of one individual,
 * in their new order, and their user references (REFN). The answer is the individual's new PersonResponse.
 */
suspend fun handleNames(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<NamesRequest>()
    request.problem()?.let { throw ServiceException(ERROR_CODE_GENERAL, it.english, 400) }
    val db = requireDb(call.env)
    saveNames(db, request, changeDate(nowIso()), user.id)
    return personResponse(db, request.individual)
}

/** "2026-12-06T10:15:00.000Z" as the importer writes gcCHAN: "2026-12-06 10:15:00" */
internal fun changeDate(iso: String): String = iso.take(19).replace('T', ' ')

private external interface StoredNameRow {
    val id: Int
    val gcName: String?
    val gcTYPE: String?
    val seq: Int?
    val use_in: String?
    val is_wrong: Int?
}

/**
 * Stores the names of [request] in one transaction; [changed] goes in gcCHAN of what changes, and
 * the history says that [userId] changed it.
 */
internal suspend fun saveNames(db: D1Database, request: NamesRequest, changed: String, userId: Int? = null) {
    val history = History(userId, changed)
    db.prepare("SELECT id FROM ${S.INDI.name} WHERE id = ?").bind(request.individual).first<Any>().await()
        ?: throw ServiceException(ERROR_CODE_GENERAL, "No such individual", 404)
    val stored = db.prepare("SELECT id, gcName, gcTYPE, seq, $COLUMN_USE_IN, $COLUMN_IS_WRONG FROM ${S.NAME.name} WHERE indi_id = ? ORDER BY seq, id")
        .bind(request.individual).all<StoredNameRow>().await().results
        .map { StoredName(it.id, it.gcName.orEmpty(), it.seq ?: 0, it.gcTYPE.orEmpty(), it.use_in, it.is_wrong == 1) }
    val names = nameStatements(request.individual, stored, request.names, changed, history)
        ?: throw ServiceException(ERROR_CODE_EDIT_CONFLICT, "The names were changed meanwhile: reload the individual", 409)
    val refns = request.refns?.let { edits ->
        val storedRefns = db.prepare(
            "SELECT r.id, r.gcRefn, r.gcType FROM ${S.LINK_INDI_REFN.name} l JOIN ${S.REFN.name} r ON r.id = l.refn_id WHERE l.indi_id = ?",
        ).bind(request.individual).all<StoredRefnRow>().await().results
            .map { StoredRefn(it.id, it.gcRefn.orEmpty(), it.gcType.orEmpty()) }
        refnStatements(request.individual, storedRefns, edits)
            ?: throw ServiceException(ERROR_CODE_EDIT_CONFLICT, "The references were changed meanwhile: reload the individual", 409)
    }.orEmpty()
    val record = request.record?.let { recordChange(db, request.individual, it, changed) }
    val own = listOfNotNull(useInStatement(S.INDI, request.individual, request.useIn), record?.statement)
    val individualChanges = listOfNotNull(
        changedFields("references" to refns.isNotEmpty(), COLUMN_USE_IN to (request.useIn != null)),
        record?.fields,
    ).joinToString(", ").ifEmpty { null }
    val individualHistory = listOfNotNull(individualChanges?.let { history.updated(S.INDI, request.individual, it) })
    // The names bring the change date of the individual; else the references or their own use_in do
    val others = refns + own
    val statements = (if (names.isNotEmpty() || others.isEmpty()) names + others else others + changeStatement(request.individual, changed)) +
        individualHistory
    if (statements.isEmpty()) return
    db.batch(statements.map { db.prepare(it.sql).bind(*it.args.toTypedArray()) }.toTypedArray()).await()
}

private external interface RecordRow {
    val xref_id: String?
    val gcSEX: String?
    val gcRIN: String?
    val gcRFN: String?
    val gcAFN: String?
    val gcRESN: String?
}

/** The update of the individual's own fields, and their names ("sex, rin"); null when nothing changes */
internal class RecordChange(val statement: SqlStatement, val fields: String)

/** The tables whose records have an XREF: one id is used once in a GEDCOM file */
private val XREF_TABLES = listOf(S.INDI, S.FAM, S.SOUR, S.REPO, S.NOTE, S.OBJE)

internal suspend fun recordChange(db: D1Database, individual: Int, edit: IndividualRecordEdit, changed: String): RecordChange? {
    val stored = db.prepare("SELECT xref_id, gcSEX, gcRIN, gcRFN, gcAFN, gcRESN FROM ${S.INDI.name} WHERE id = ?")
        .bind(individual).first<RecordRow>().await() ?: throw ServiceException(ERROR_CODE_GENERAL, "No such individual", 404)
    val xref = normalizedXref(edit.xrefId).orNone()
    val rin = edit.rin.trim().orNone()
    val rfn = edit.rfn.trim().orNone()
    val afn = edit.afn.trim().orNone()
    val resn = edit.resn.trim().orNone()
    val fields = changedFields(
        "sex" to (edit.sex != (stored.gcSEX.orNone() ?: "U")),
        "id" to (xref != stored.xref_id.orNone()),
        "rin" to (rin != stored.gcRIN.orNone()),
        "rfn" to (rfn != stored.gcRFN.orNone()),
        "afn" to (afn != stored.gcAFN.orNone()),
        "restriction" to (resn != stored.gcRESN.orNone()),
    ) ?: return null
    if (xref != null && xref != stored.xref_id.orNone()) {
        val taken = XREF_TABLES.any { table -> ids(db, "SELECT id FROM ${table.name} WHERE xref_id = ? LIMIT 1", xref).isNotEmpty() }
        if (taken) badRequest(EditProblem.XREF_TAKEN.english)
    }
    return RecordChange(
        SqlStatement(
            "UPDATE ${S.INDI.name} SET gcSEX = ?, xref_id = ?, gcRIN = ?, gcRFN = ?, gcAFN = ?, gcRESN = ?, gcCHAN = ? WHERE id = ?",
            listOf(edit.sex, xref, rin, rfn, afn, resn, changed, individual),
        ),
        fields,
    )
}

/**
 * Sets where a record of [table] (gc_INDI, gc_NAME, gc_EVEN or gc_NOTE) is used: the one with
 * [id], or the one just inserted when null. Nothing when [useIn] is null (left as it is).
 */
internal fun useInStatement(table: Table, id: Int?, useIn: String?): SqlStatement? {
    if (useIn == null) return null
    val value = formatUseIn(parseUseIn(useIn))
    return if (id != null) SqlStatement("UPDATE ${table.name} SET $COLUMN_USE_IN = ? WHERE id = ?", listOf(value, id))
    else SqlStatement("UPDATE ${table.name} SET $COLUMN_USE_IN = ? WHERE id = (SELECT max(id) FROM ${table.name})", listOf(value))
}

/** Marks a name or an event as wrong or not: the one with [id], or the one just inserted when null */
internal fun wrongStatement(table: Table, id: Int?, wrong: Boolean): SqlStatement {
    val value = if (wrong) 1 else null
    return if (id != null) SqlStatement("UPDATE ${table.name} SET $COLUMN_IS_WRONG = ? WHERE id = ?", listOf(value, id))
    else SqlStatement("UPDATE ${table.name} SET $COLUMN_IS_WRONG = ? WHERE id = (SELECT max(id) FROM ${table.name})", listOf(value))
}

/** One SQL statement and its parameters */
data class SqlStatement(val sql: String, val args: List<Any?>)

/** A name as it is stored */
data class StoredName(val id: Int, val gedcom: String, val seq: Int, val type: String = "", val useIn: String? = null, val wrong: Boolean = false)

/**
 * The statements that turn the [stored] names of [individual] into [edits], whose order gives the
 * sequence (1, 2, ...). A name whose parts and place stay the same is not touched; a removed name
 * takes its citations and its notes with it (a note used elsewhere too only loses the link). Null when an edit has an id that is not
 * among the stored names (removed meanwhile, or of another individual).
 */
internal fun nameStatements(
    individual: Int,
    stored: List<StoredName>,
    edits: List<NameEdit>,
    changed: String,
    history: History? = null,
): List<SqlStatement>? {
    val byId = stored.associateBy { it.id }
    if (edits.any { it.id != null && it.id !in byId }) return null
    val kept = edits.mapNotNull { it.id }.toSet()
    val result = mutableListOf<SqlStatement>()
    for (name in stored.filter { it.id !in kept }) {
        // Its notes used nowhere else first; the database deletes its links and citations
        result += noteDeleteStatements(onlyUsedBy(S.LINK_NAME_NOTE, "name_id"), listOf(name.id))
        result += SqlStatement("DELETE FROM ${S.NAME.name} WHERE id = ?", listOf(name.id))
        history?.let { result += it.deleted(S.NAME, name.id) }
    }
    for ((index, edit) in edits.withIndex()) {
        val seq = index + 1
        val parts = edit.parts()
        val type = edit.type.trim()
        val values = listOf(parts.gedcom(), parts.given, parts.surname, parts.plain(), type.ifEmpty { null })
        val old = edit.id?.let { byId.getValue(it) }
        // Where it is used: only when the edit says, and it differs
        val useIn = edit.useIn?.let { formatUseIn(parseUseIn(it)) }
        val useInChanged = edit.useIn != null && (old == null || useIn != old.useIn)
        val wrongChanged = edit.wrong != null && edit.wrong != (old?.wrong ?: false)
        val oldParts = old?.let { nameParts(it.gedcom) }
        val fields = changedFields(
            "given" to (parts.given != (oldParts?.given ?: "")),
            "surname" to (parts.surname != (oldParts?.surname ?: "")),
            "suffix" to (parts.suffix != (oldParts?.suffix ?: "")),
            "type" to (type != (old?.type ?: "")),
            "order" to (old != null && old.seq != seq),
            COLUMN_USE_IN to useInChanged,
            "wrong" to wrongChanged,
        )
        when {
            old == null -> result += SqlStatement(
                "INSERT INTO ${S.NAME.name} (indi_id, code, seq, gcName, gcGIVN, gcSURN, searchname, gcTYPE, gcCHAN) " +
                    "VALUES (?, 'NAME', ?, ?, ?, ?, ?, ?, ?)",
                listOf(individual, seq) + values + changed,
            )
            nameParts(old.gedcom) != parts || old.type != type -> result += SqlStatement(
                "UPDATE ${S.NAME.name} SET seq = ?, gcName = ?, gcGIVN = ?, gcSURN = ?, searchname = ?, gcTYPE = ?, gcCHAN = ? " +
                    "WHERE id = ? AND indi_id = ?",
                listOf(seq) + values + listOf(changed, old.id, individual),
            )
            old.seq != seq -> result += SqlStatement(
                "UPDATE ${S.NAME.name} SET seq = ? WHERE id = ? AND indi_id = ?",
                listOf(seq, old.id, individual),
            )
        }
        if (useInChanged) result += useInStatement(S.NAME, old?.id, useIn.orEmpty())!!
        if (wrongChanged) result += wrongStatement(S.NAME, old?.id, edit.wrong == true)
        if (history != null) {
            if (old == null) result += history.inserted(S.NAME, fields)
            else if (fields != null) result += history.updated(S.NAME, old.id, fields)
        }
    }
    if (result.isNotEmpty()) {
        // GEDCOM keeps one change date per record: the names belong to the individual
        result += changeStatement(individual, changed)
    }
    return result
}

private fun changeStatement(individual: Int, changed: String) =
    SqlStatement("UPDATE ${S.INDI.name} SET gcCHAN = ? WHERE id = ?", listOf(changed, individual))

private external interface StoredRefnRow {
    val id: Int
    val gcRefn: String?
    val gcType: String?
}

/** A user reference (REFN) as it is stored */
data class StoredRefn(val id: Int, val value: String, val type: String = "")

/**
 * The statements that turn the [stored] user references of [individual] into [edits]. A removed
 * reference loses its link, and the trigger deletes it; a new one comes at the end. Null when an
 * edit has an id that is not among the stored references.
 */
fun refnStatements(individual: Int, stored: List<StoredRefn>, edits: List<RefnEdit>): List<SqlStatement>? {
    val byId = stored.associateBy { it.id }
    if (edits.any { it.id != null && it.id !in byId }) return null
    val kept = edits.mapNotNull { it.id }.toSet()
    val result = mutableListOf<SqlStatement>()
    for (refn in stored.filter { it.id !in kept }) {
        result += SqlStatement("DELETE FROM ${S.LINK_INDI_REFN.name} WHERE indi_id = ? AND refn_id = ?", listOf(individual, refn.id))
    }
    for (edit in edits) {
        val value = edit.value.trim()
        val type = edit.type.trim()
        val old = edit.id?.let { byId.getValue(it) }
        if (old == null) {
            result += SqlStatement("INSERT INTO ${S.REFN.name} (gcRefn, gcType) VALUES (?, ?)", listOf(value, type.ifEmpty { null }))
            result += SqlStatement(
                "INSERT INTO ${S.LINK_INDI_REFN.name} (indi_id, refn_id) VALUES (?, (SELECT max(id) FROM ${S.REFN.name}))",
                listOf(individual),
            )
        } else if (old.value != value || old.type != type) {
            result += SqlStatement("UPDATE ${S.REFN.name} SET gcRefn = ?, gcType = ? WHERE id = ?", listOf(value, type.ifEmpty { null }, old.id))
        }
    }
    return result
}
