package org.barend.aitona.gedcom

import kotlinx.coroutines.await
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_GENERAL
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requireImportTokenOr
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
 * For the CLI with the IMPORT_TOKEN secret as bearer token, or a user with EDIT.
 * Each batch of statements is a transaction, but the import as a whole is not: a failure halfway
 * leaves the database incomplete, which the error says. Importing again repairs it.
 */
suspend fun handleImport(call: Call): Response {
    requireImportTokenOr(call, Permission.EDIT)
    val db = requireDb(call.env)

    val mark = call.url.searchParams.get(IMPORT_MARK_PARAMETER) ?: "import"
    if (!isValidMarkTag(mark)) throw ServiceException(ERROR_CODE_GENERAL, "Invalid mark", 400)

    val declaredLength = call.request.headers.get("Content-Length")?.toLongOrNull()
    if (declaredLength != null && declaredLength > MAX_GEDCOM_BYTES) tooLarge()
    val bytes = requestBytes(call)
    if (bytes.size > MAX_GEDCOM_BYTES) tooLarge()
    if (bytes.isEmpty()) throw ServiceException(ERROR_CODE_GENERAL, "Empty GEDCOM file", 400)

    val isAddition = call.url.searchParams.get(IMPORT_MODE_PARAMETER) == IMPORT_MODE_ADD
    val base = if (isAddition) readBase(db) else null
    val result = GedcomImporter(ImportOptions(markTag = mark, base = base)).import(bytes)
    if (result.errors.isNotEmpty()) {
        console.warn("Additions '$mark' refused: ${result.errors.size} errors")
        throw ServiceException(ERROR_CODE_GENERAL, "Nothing added: " + result.errors.take(10).joinToString("; "), 400)
    }
    val statements = (if (isAddition) emptyList() else SqlExport.deleteStatements()) + SqlExport.inserts(result.database)
    val groups = batches(statements)
    for ((i, group) in groups.withIndex()) {
        try {
            db.batch(group.map { db.prepare(it) }.toTypedArray()).await()
        } catch (e: Throwable) {
            console.error("Import: batch ${i + 1} of ${groups.size} failed: ${e.message}")
            throw ServiceException(
                ERROR_CODE_GENERAL,
                if (i == 0) "Import failed; nothing changed" else "Import failed halfway; the data is incomplete",
                500,
            )
        }
    }

    val imported = result.database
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
        ),
    )
}

/** What an additions import needs to know of the database: the same queries as the CLI runs */
private suspend fun readBase(db: D1Database): BaseDatabase =
    BaseDatabase.fromResults(BaseDatabase.QUERIES.map { sql -> db.prepare(sql).raw().await().map { it.toList() } })

private fun tooLarge(): Nothing =
    throw ServiceException(ERROR_CODE_GENERAL, "GEDCOM file larger than $MAX_GEDCOM_BYTES bytes", 413)

/** The request body as bytes: a Kotlin/JS ByteArray is an Int8Array. */
private suspend fun requestBytes(call: Call): ByteArray {
    val buffer = call.request.asDynamic().arrayBuffer().unsafeCast<Promise<ArrayBuffer>>().await()
    return Int8Array(buffer).unsafeCast<ByteArray>()
}
