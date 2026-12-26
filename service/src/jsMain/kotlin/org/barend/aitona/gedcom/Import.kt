package org.barend.aitona.gedcom

import kotlinx.coroutines.await
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_GENERAL
import org.barend.aitona.foundation.Env
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.person.History
import org.barend.aitona.person.changeDate
import org.barend.aitona.foundation.readBody
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requirePermission
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.importer.BaseDatabase
import org.barend.aitona.importer.GedcomImporter
import org.barend.aitona.importer.ImportOptions
import org.barend.aitona.importer.Schema
import org.barend.aitona.importer.SqlExport
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int8Array
import web.http.Response
import kotlin.js.Promise

/**
 * POST /import: the body is a GEDCOM file. It replaces all genealogy data in the database; with
 * mode=add, an additions file adds its records instead (ImportOptions.base): only inserts, refused
 * as a whole when an XREF is unknown or the mark was imported before.
 *
 * For an administrator (MANAGE_USERS): it replaces what everyone edited. So replacing is only
 * allowed while the database has no individuals, or when the var ALLOW_REPLACING_IMPORT is "true"
 * ([canReplace]); otherwise only additions are accepted.
 * The import adds one row to the history (ai_edit_history).
 * Each batch of statements is a transaction, but the import as a whole is not: a failure halfway
 * leaves the database incomplete, which the error says. Importing again repairs it.
 */
suspend fun handleImport(call: Call): Response {
    val user = requirePermission(call, Permission.MANAGE_USERS)
    val db = requireDb(call.env)

    val mark = call.url.searchParams.get(IMPORT_MARK_PARAMETER) ?: "import"
    if (!isValidMarkTag(mark)) throw ServiceException(ERROR_CODE_GENERAL, "Invalid mark", 400)

    val bytes = Int8Array(readBody(call.request, MAX_GEDCOM_BYTES.toLong(), ::tooLarge)).unsafeCast<ByteArray>()
    if (bytes.isEmpty()) throw ServiceException(ERROR_CODE_GENERAL, "Empty GEDCOM file", 400)

    val isAddition = call.url.searchParams.get(IMPORT_MODE_PARAMETER) == IMPORT_MODE_ADD
    if (!isAddition && !canReplace(call.env, db)) {
        throw ServiceException(ERROR_CODE_GENERAL, "Replacing all data is turned off (ALLOW_REPLACING_IMPORT); additions are possible", 403)
    }
    val base = if (isAddition) readBase(db) else null
    val result = GedcomImporter(ImportOptions(markTag = mark, base = base)).import(bytes)
    if (result.errors.isNotEmpty()) {
        console.warn("Additions '$mark' refused: ${result.errors.size} errors")
        throw ServiceException(ERROR_CODE_GENERAL, "Nothing added: " + result.errors.take(10).joinToString("; "), 400)
    }
    val statements = (if (isAddition) emptyList() else SqlExport.deleteStatements()) + SqlExport.inserts(result.database)
    val groups = batches(statements)
    val imported = result.database
    // One row in the history for the whole file, before it starts, so that also a failed import
    // shows; the records keep their own change dates. A replace gives the ids to other records:
    // the rows before it refer to the data before it.
    val history = History(user.id, changeDate(nowIso()))
    val detail = (if (isAddition) "add" else "replace (the ids of earlier rows refer to the data before)") +
        ", mark $mark: ${imported.count(Schema.INDI)} individuals, ${imported.count(Schema.FAM)} families"
    history.imported(detail).let { db.prepare(it.sql).bind(*it.args.toTypedArray()).run().await() }
    for ((i, group) in groups.withIndex()) {
        try {
            db.batch(group.map { db.prepare(it) }.toTypedArray()).await()
        } catch (e: Throwable) {
            console.error("Import: batch ${i + 1} of ${groups.size} failed: ${e.message}")
            val failure = history.imported("failed in batch ${i + 1} of ${groups.size}" + if (i == 0) ": nothing changed" else ": incomplete")
            try {
                db.prepare(failure.sql).bind(*failure.args.toTypedArray()).run().await()
            } catch (logError: Throwable) {
                console.error("Import: could not record the failure: ${logError.message}")
            }
            throw ServiceException(
                ERROR_CODE_GENERAL,
                if (i == 0) "Import failed; nothing changed" else "Import failed halfway; the data is incomplete",
                500,
            )
        }
    }

    console.log("${if (isAddition) "Additions" else "Import"} '$mark': ${imported.count(Schema.INDI)} individuals in ${groups.size} batches")
    return jsonResponse(
        ImportResponse(
            individuals = imported.count(Schema.INDI),
            families = imported.count(Schema.FAM),
            events = imported.count(Schema.EVEN),
            sources = imported.count(Schema.SOUR),
            notes = imported.count(Schema.NOTE),
            rowsWritten = SqlExport.rowsWritten(imported),
            messages = result.messages.take(MAX_IMPORT_MESSAGES),
            messageCount = result.messages.size,
            newXrefs = result.newXrefs,
            names = imported.count(Schema.NAME),
        ),
    )
}

/** GET /import: whether an import may replace all data now */
suspend fun handleImportInfo(call: Call): Response {
    requirePermission(call, Permission.MANAGE_USERS)
    return jsonResponse(ImportInfoResponse(canReplace(call.env, requireDb(call.env))))
}

/** A replacing import: while the database has no individuals, or when the var allows it */
suspend fun canReplace(env: Env, db: D1Database): Boolean =
    env.ALLOW_REPLACING_IMPORT == "true" || db.prepare("SELECT 1 FROM gc_INDI LIMIT 1").first<Any>().await() == null

/** What an additions import needs to know of the database: the same queries as the CLI runs */
private suspend fun readBase(db: D1Database): BaseDatabase =
    BaseDatabase.fromResults(BaseDatabase.QUERIES.map { sql -> db.prepare(sql).raw().await().map { it.toList() } })

private fun tooLarge(): Nothing =
    throw ServiceException(ERROR_CODE_GENERAL, "GEDCOM file larger than $MAX_GEDCOM_BYTES bytes", 413)

