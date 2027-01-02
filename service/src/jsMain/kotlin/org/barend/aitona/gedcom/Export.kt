package org.barend.aitona.gedcom

import kotlinx.coroutines.await
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requireReader
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.headersOf
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.foundation.requireWithinCallerLimit
import org.barend.aitona.gedcom.EXPORT_MEDIA_PARAMETER
import org.barend.aitona.gedcom.EXPORT_NOTES_PARAMETER
import org.barend.aitona.gedcom.EXPORT_PERSON_PARAMETER
import org.barend.aitona.gedcom.EXPORT_SCOPE_PARAMETER
import org.barend.aitona.gedcom.EXPORT_SOURCES_PARAMETER
import org.barend.aitona.gedcom.ExportRequest
import org.barend.aitona.gedcom.ExportScope
import org.barend.aitona.importer.EXPORTED_TABLES
import org.barend.aitona.importer.ExportOptions
import org.barend.aitona.importer.GedcomExporter
import org.barend.aitona.importer.Row
import org.barend.aitona.importer.Table
import org.barend.aitona.importer.exportQuery
import org.barend.aitona.importer.exportRow
import org.barend.aitona.importer.exportedRows
import org.barend.aitona.importer.gedcomDate
import org.barend.aitona.person.badRequest
import web.http.BodyInit
import web.http.Response
import web.http.ResponseInit

/** The media type of GEDCOM files, as FamilySearch registered it */
private const val GEDCOM_CONTENT_TYPE = "text/vnd.familysearch.gedcom; charset=utf-8"

/** GET /export: the tree (everyone, or a branch around a person) as a GEDCOM file, for a user with VIEW (as /tree); it reads every row, so seldom */
suspend fun handleExport(call: Call): Response {
    requireReader(call, Permission.VIEW)
    requireWithinCallerLimit(call, call.env.EXPORT_LIMITER, "EXPORT_LIMITER", "export")
    val request = exportRequestOf { call.url.searchParams.get(it) }
    val isoDate = nowIso().take(10)
    val fileName = exportFileName(isoDate)
    val text = exportGedcom(requireDb(call.env), isoDate, fileName, request)
    return Response(
        BodyInit(text),
        ResponseInit(
            status = 200.toShort(),
            headers = headersOf(
                "Content-Type" to GEDCOM_CONTENT_TYPE,
                "Content-Disposition" to "attachment; filename=\"$fileName\"",
                // The web apps read the file name from there
                "Access-Control-Expose-Headers" to "Content-Disposition",
            ),
        ),
    )
}

/** The query of GET /export as an [ExportRequest]: a bad value is a 400; a branch needs its person */
internal fun exportRequestOf(get: (String) -> String?): ExportRequest {
    val scope = get(EXPORT_SCOPE_PARAMETER)?.let { value ->
        ExportScope.entries.firstOrNull { it.parameter == value } ?: badRequest("Unknown scope: $value")
    } ?: ExportScope.EVERYONE
    val person = get(EXPORT_PERSON_PARAMETER)?.let { it.toIntOrNull() ?: badRequest("The person must be a number") }
    if (scope != ExportScope.EVERYONE && person == null) badRequest("The scope ${scope.parameter} needs a person")
    return ExportRequest(
        scope = scope,
        person = person,
        media = switch(get(EXPORT_MEDIA_PARAMETER), default = false),
        notes = switch(get(EXPORT_NOTES_PARAMETER), default = true),
        sources = switch(get(EXPORT_SOURCES_PARAMETER), default = true),
    )
}

/** A switch of the query: 1 or 0, the default when absent */
private fun switch(value: String?, default: Boolean): Boolean = when (value) {
    null -> default
    "1" -> true
    "0" -> false
    else -> badRequest("A switch is 1 or 0, not $value")
}

/** The tree as a GEDCOM file: everyone by default, or the branch of [request]; [isoDate] ("2026-12-06") goes in the header */
internal suspend fun exportGedcom(
    db: D1Database,
    isoDate: String,
    fileName: String,
    request: ExportRequest = ExportRequest(),
): String {
    val rows = HashMap<Table, List<Row>>()
    for (table in EXPORTED_TABLES) {
        rows[table] = db.prepare(exportQuery(table)).raw().await().map { exportRow(table, it.toList()) }
    }
    val (year, month, day) = isoDate.split('-').map { it.toInt() }
    val options = ExportOptions(
        gedcomDate(year, month, day),
        fileName,
        referencedOnly = request.scope != ExportScope.EVERYONE,
    )
    return GedcomExporter(exportedRows(request) { rows.getValue(it) }, options).export()
}
