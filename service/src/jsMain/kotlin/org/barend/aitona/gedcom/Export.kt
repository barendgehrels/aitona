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
import org.barend.aitona.importer.EXPORTED_TABLES
import org.barend.aitona.importer.ExportOptions
import org.barend.aitona.importer.GedcomExporter
import org.barend.aitona.importer.Row
import org.barend.aitona.importer.Table
import org.barend.aitona.importer.exportQuery
import org.barend.aitona.importer.exportRow
import org.barend.aitona.importer.gedcomDate
import web.http.BodyInit
import web.http.Response
import web.http.ResponseInit

/** The media type of GEDCOM files, as FamilySearch registered it */
private const val GEDCOM_CONTENT_TYPE = "text/vnd.familysearch.gedcom; charset=utf-8"

/** GET /export: the whole tree as a GEDCOM file, for a user with VIEW (as /tree); it reads every row, so seldom */
suspend fun handleExport(call: Call): Response {
    requireReader(call, Permission.VIEW)
    requireWithinCallerLimit(call, call.env.EXPORT_LIMITER, "EXPORT_LIMITER", "export")
    val isoDate = nowIso().take(10)
    val fileName = exportFileName(isoDate)
    val text = exportGedcom(requireDb(call.env), isoDate, fileName)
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

/** The database as a GEDCOM file; [isoDate] ("2026-12-06") goes in the header */
internal suspend fun exportGedcom(db: D1Database, isoDate: String, fileName: String): String {
    val rows = HashMap<Table, List<Row>>()
    for (table in EXPORTED_TABLES) {
        rows[table] = db.prepare(exportQuery(table)).raw().await().map { exportRow(table, it.toList()) }
    }
    val (year, month, day) = isoDate.split('-').map { it.toInt() }
    return GedcomExporter({ rows.getValue(it) }, ExportOptions(gedcomDate(year, month, day), fileName)).export()
}
