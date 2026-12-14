package org.barend.aitona.gedcom

import kotlinx.serialization.Serializable

/**
 * The answer of POST /import (the request body is the GEDCOM file itself).
 * [messages] are the importer's warnings, at most [MAX_IMPORT_MESSAGES]; [messageCount] is the total.
 */
@Serializable
data class ImportResponse(
    val individuals: Int,
    val families: Int,
    val events: Int,
    val sources: Int,
    val notes: Int,
    /** Rows written to the database, as D1 counts them: records plus index entries */
    val rowsWritten: Int,
    val messages: List<String>,
    val messageCount: Int,
    /** Additions: the XREF in the file of each new individual and family, and the XREF it got */
    val newXrefs: Map<String, String> = emptyMap(),
    /** All names, the main ones and the others */
    val names: Int = 0,
)

const val MAX_IMPORT_MESSAGES = 200

/** The largest GEDCOM file the service accepts, in bytes */
const val MAX_GEDCOM_BYTES = 50 * 1024 * 1024

/** POST /import, for an administrator: the body is the GEDCOM file. GET /import: [ImportInfoResponse] */
const val PATH_IMPORT = "import"

/**
 * The answer of GET /import, for an administrator. [canReplace]: an import may replace all data,
 * because the database has no individuals yet or the var ALLOW_REPLACING_IMPORT is "true";
 * otherwise only additions are accepted.
 */
@Serializable
data class ImportInfoResponse(val canReplace: Boolean)

/** The query parameter of POST /import that sets mark_tag of every record */
const val IMPORT_MARK_PARAMETER = "mark"
const val MARK_TAG_MAX_LENGTH = 32

/**
 * The query parameter of POST /import for an additions file: mode=add adds its records to the
 * database (its XREFs refer to the records there), instead of replacing all data.
 */
const val IMPORT_MODE_PARAMETER = "mode"
const val IMPORT_MODE_ADD = "add"

/** A mark tag: 1 to 32 letters, digits, '-' or '_' (it was a varchar(32) in the original). */
fun isValidMarkTag(tag: String): Boolean =
    tag.length in 1..MARK_TAG_MAX_LENGTH && tag.all { it.isLetterOrDigit() || it == '-' || it == '_' }

/**
 * GET /export: the whole tree as a GEDCOM 5.5.1 file (UTF-8), for any user with VIEW. The name of
 * the file is in Content-Disposition, made by [exportFileName].
 */
const val PATH_EXPORT = "export"

/** "aitona-2026-12-06.ged", for the ISO date of the day */
fun exportFileName(isoDate: String): String = "aitona-$isoDate.ged"

/** The file name in a Content-Disposition header (attachment; filename="..."); null without one */
fun fileNameOfDisposition(header: String?): String? =
    header?.let { Regex("""filename="([^"]+)"""").find(it)?.groupValues?.get(1) }
