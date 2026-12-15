package org.barend.aitona.person

import kotlinx.coroutines.await
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requirePermission
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_GENERAL
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.importer.Schema as S
import web.http.Response

// Sources and repositories (core's SourcesInterface), for a user with EDIT. Each change is one
// batch with its history.

/** POST /source with core's SourceRequest: one source with all its fields */
suspend fun handleSource(call: Call): Response {
    requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<SourceRequest>()
    return jsonResponse(sourceDetails(requireDb(call.env), request.id))
}

/** POST /source/save with core's SourceEdit: the source as it is now */
suspend fun handleSaveSource(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val edit = call.decodeBody<SourceEdit>()
    val db = requireDb(call.env)
    val id = saveSource(db, edit, changeDate(nowIso()), user.id)
    return jsonResponse(sourceDetails(db, id))
}

/** POST /source/delete with core's SourceRequest: the sources left */
suspend fun handleDeleteSource(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<SourceRequest>()
    val db = requireDb(call.env)
    deleteSource(db, request.id, changeDate(nowIso()), user.id)
    return jsonResponse(SourcesResponse(sourceSummaries(db)))
}

/** POST /repositories: all repositories */
suspend fun handleRepositories(call: Call): Response {
    requirePermission(call, Permission.EDIT)
    return jsonResponse(RepositoriesResponse(repositories(requireDb(call.env))))
}

/** POST /repository/save with core's RepositoryEdit: the repository as it is now */
suspend fun handleSaveRepository(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val edit = call.decodeBody<RepositoryEdit>()
    val db = requireDb(call.env)
    val id = saveRepository(db, edit, changeDate(nowIso()), user.id)
    return jsonResponse(repositories(db).first { it.id == id })
}

/** POST /repository/delete with core's RepositoryRequest: the repositories left */
suspend fun handleDeleteRepository(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<RepositoryRequest>()
    val db = requireDb(call.env)
    deleteRepository(db, request.id, changeDate(nowIso()), user.id)
    return jsonResponse(RepositoriesResponse(repositories(db)))
}

private external interface SummaryRow {
    val id: Int
    val gcTITL: String?
    val gcAUTH: String?
    val gcABBR: String?
}

/** All sources, by title (else abbreviation) */
internal suspend fun sourceSummaries(db: D1Database): List<SourceSummary> =
    db.prepare("SELECT id, gcTITL, gcAUTH, gcABBR FROM ${S.SOUR.name} ORDER BY coalesce(gcTITL, gcABBR) COLLATE NOCASE, id")
        .all<SummaryRow>().await().results.map { SourceSummary(it.id, it.gcTITL, it.gcAUTH, it.gcABBR) }

private external interface SourceRow {
    val id: Int
    val gcABBR: String?
    val gcTITL: String?
    val gcAUTH: String?
    val gcPUBL: String?
    val gcTEXT: String?
}

private external interface RecordedEventRow {
    val id: Int
    val gcEVEN: String?
    val gcDATE: String?
    val gcPLAC: String?
}

private external interface RepositoryCitationRow {
    val id: Int
    val repo_id: Int?
    val gcCALN: String?
    val gcMEDI: String?
}

private external interface UseCountRow {
    val n: Int
}

private suspend fun count(db: D1Database, sql: String, vararg args: Any?): Int =
    db.prepare(sql).bind(*args).first<UseCountRow>().await()?.n ?: 0

private fun sourceGone(): Nothing = conflict("The source was changed meanwhile: reload it")

internal suspend fun sourceDetails(db: D1Database, id: Int): SourceDetails {
    val source = db.prepare("SELECT id, gcABBR, gcTITL, gcAUTH, gcPUBL, gcTEXT FROM ${S.SOUR.name} WHERE id = ?")
        .bind(id).first<SourceRow>().await() ?: throw ServiceException(ERROR_CODE_GENERAL, "No such source", 404)
    val events = db.prepare("SELECT id, gcEVEN, gcDATE, gcPLAC FROM ${S.EVEN_REC.name} WHERE sour_id = ? ORDER BY id")
        .bind(id).all<RecordedEventRow>().await().results
        .map { RecordedEvent(it.id, it.gcEVEN.orEmpty(), it.gcDATE.orEmpty(), it.gcPLAC.orEmpty()) }
    val repositories = db.prepare("SELECT id, repo_id, gcCALN, gcMEDI FROM ${S.RCIT.name} WHERE sour_id = ? ORDER BY id")
        .bind(id).all<RepositoryCitationRow>().await().results
        .map { SourceRepository(it.id, it.repo_id ?: 0, it.gcCALN.orEmpty(), it.gcMEDI.orEmpty()) }
    return SourceDetails(
        source.id, source.gcABBR, source.gcTITL, source.gcAUTH, source.gcPUBL, source.gcTEXT, events, repositories,
        citations = count(db, "SELECT count(*) AS n FROM ${S.CIT.name} WHERE sour_id = ?", id),
    )
}

/**
 * Stores [edit] in one transaction: a new source, or the change of one with its recorded events
 * and repositories (rows with an id kept, the others added, the missing ones removed); its id.
 */
internal suspend fun saveSource(db: D1Database, edit: SourceEdit, changed: String, userId: Int? = null): Int {
    sourceProblem(edit)?.let { badRequest(it.english) }
    val repositoryIds = edit.repositories.map { it.repository }.distinct()
    val known = ids(db, "SELECT id FROM ${S.REPO.name} WHERE id IN (SELECT value FROM json_each(?))", repositoryIds.joinToString(",", "[", "]"))
    if (known.size != repositoryIds.size) conflict("A repository was deleted meanwhile: reload the source")
    val fields = listOf(edit.abbreviation, edit.title, edit.author, edit.publication, edit.text).map { it.trim().orNone() }
    val history = History(userId, changed)
    val statements = mutableListOf<SqlStatement>()
    val id = edit.id
    val source: Int
    if (id == null) {
        source = nextId(db, S.SOUR.name)
        statements += SqlStatement(
            "INSERT INTO ${S.SOUR.name} (id, xref_id, gcABBR, gcTITL, gcAUTH, gcPUBL, gcTEXT, gcCHAN) VALUES (?, ?, ?, ?, ?, ?, ?, ?)",
            listOf(source, newXref(db, S.SOUR.name, "S", source)) + fields + changed,
        )
        statements += history.inserted(S.SOUR, source, null)
    } else {
        source = id
        val old = db.prepare("SELECT id, gcABBR, gcTITL, gcAUTH, gcPUBL, gcTEXT FROM ${S.SOUR.name} WHERE id = ?")
            .bind(id).first<SourceRow>().await() ?: sourceGone()
        val oldFields = listOf(old.gcABBR, old.gcTITL, old.gcAUTH, old.gcPUBL, old.gcTEXT).map { it.orNone() }
        statements += SqlStatement(
            "UPDATE ${S.SOUR.name} SET gcABBR = ?, gcTITL = ?, gcAUTH = ?, gcPUBL = ?, gcTEXT = ?, gcCHAN = ? WHERE id = ?",
            fields + listOf(changed, id),
        )
        val stored = sourceDetails(db, id)
        val eventRows = rowStatements(
            S.EVEN_REC.name, source, stored.events.mapNotNull { it.id }, edit.events.map { it.id },
            columns = "gcEVEN, gcDATE, gcPLAC",
            values = edit.events.map { listOf(it.events.trim(), it.date.trim().orNone(), it.place.trim().orNone()) },
        )
        val repositoryRows = rowStatements(
            S.RCIT.name, source, stored.repositories.mapNotNull { it.id }, edit.repositories.map { it.id },
            columns = "repo_id, gcCALN, gcMEDI",
            values = edit.repositories.map { listOf(it.repository, it.callNumber.trim().orNone(), it.mediaType.trim().orNone()) },
        )
        val names = listOf("abbreviation", "title", "author", "publication", "text")
        val changedNames = names.indices.filter { fields[it] != oldFields[it] }.map { names[it] } +
            listOfNotNull(
                // A new row has no id, so it differs from every stored one
                "events".takeIf { stored.events != edit.events.map { RecordedEvent(it.id, it.events.trim(), it.date.trim(), it.place.trim()) } },
                "repositories".takeIf {
                    stored.repositories != edit.repositories.map { SourceRepository(it.id, it.repository, it.callNumber.trim(), it.mediaType.trim()) }
                },
            )
        if (changedNames.isEmpty()) return source
        statements += eventRows + repositoryRows
        statements += history.updated(S.SOUR, source, changedNames.joinToString(", "))
        run(db, statements)
        return source
    }
    statements += rowStatements(
        S.EVEN_REC.name, source, emptyList(), edit.events.map { null }, "gcEVEN, gcDATE, gcPLAC",
        edit.events.map { listOf(it.events.trim(), it.date.trim().orNone(), it.place.trim().orNone()) },
    )
    statements += rowStatements(
        S.RCIT.name, source, emptyList(), edit.repositories.map { null }, "repo_id, gcCALN, gcMEDI",
        edit.repositories.map { listOf(it.repository, it.callNumber.trim().orNone(), it.mediaType.trim().orNone()) },
    )
    run(db, statements)
    return source
}

/**
 * The rows of [table] of [source] (sour_id) as the edits want them: [stored] ids left out are
 * deleted, an edit with an id updates its row, one without is inserted. A 409 for an id that is
 * not stored.
 */
private fun rowStatements(
    table: String,
    source: Int,
    stored: List<Int>,
    editIds: List<Int?>,
    columns: String,
    values: List<List<Any?>>,
): List<SqlStatement> {
    if (editIds.any { it != null && it !in stored }) sourceGone()
    val names = columns.split(", ")
    return stored.filter { it !in editIds }.map { SqlStatement("DELETE FROM $table WHERE id = ? AND sour_id = ?", listOf(it, source)) } +
        editIds.zip(values).map { (id, row) ->
            if (id == null) {
                SqlStatement("INSERT INTO $table (sour_id, $columns) VALUES (?, ${names.joinToString(", ") { "?" }})", listOf(source) + row)
            } else {
                SqlStatement("UPDATE $table SET ${names.joinToString(", ") { "$it = ?" }} WHERE id = ? AND sour_id = ?", row + listOf(id, source))
            }
        }
}

/** Deletes a source that nobody cites, with its recorded events, its repository links and its notes used nowhere else */
internal suspend fun deleteSource(db: D1Database, id: Int, changed: String, userId: Int? = null) {
    if (ids(db, "SELECT id FROM ${S.SOUR.name} WHERE id = ?", id).isEmpty()) sourceGone()
    if (count(db, "SELECT count(*) AS n FROM ${S.CIT.name} WHERE sour_id = ?", id) > 0) badRequest(EditProblem.SOURCE_CITED.english)
    run(
        db,
        listOf(
            SqlStatement("DELETE FROM ${S.EVEN_REC.name} WHERE sour_id = ?", listOf(id)),
            SqlStatement("DELETE FROM ${S.RCIT.name} WHERE sour_id = ?", listOf(id)),
            SqlStatement("DELETE FROM ${S.LINK_SOUR_REFN.name} WHERE sour_id = ?", listOf(id)),
            SqlStatement("DELETE FROM ${S.LINK_SOUR_NOTE.name} WHERE sour_id = ?", listOf(id)),
            SqlStatement("DELETE FROM ${S.LINK_SOUR_OBJE.name} WHERE sour_id = ?", listOf(id)),
            SqlStatement("DELETE FROM ${S.SOUR.name} WHERE id = ?", listOf(id)),
        ) + unusedStatements() + History(userId, changed).deleted(S.SOUR, id),
    )
}

private external interface RepositoryRow {
    val id: Int
    val gcNAME: String?
    val gcAddr: String?
    val gcCITY: String?
    val gcCTRY: String?
    val sources: Int
}

/** The first address of a repository (link_REPO_ADDR) */
private fun firstAddress(repository: String) =
    "(SELECT addr_id FROM ${S.LINK_REPO_ADDR.name} WHERE repo_id = $repository ORDER BY id LIMIT 1)"

/** All repositories, by name, with their first address and how many sources name them */
internal suspend fun repositories(db: D1Database): List<RepositorySummary> =
    db.prepare(
        "SELECT r.id, r.gcNAME, a.gcAddr, a.gcCITY, a.gcCTRY, " +
            "(SELECT count(DISTINCT sour_id) FROM ${S.RCIT.name} WHERE repo_id = r.id) AS sources " +
            "FROM ${S.REPO.name} r LEFT JOIN ${S.ADDR.name} a ON a.id = ${firstAddress("r.id")} " +
            "ORDER BY r.gcNAME COLLATE NOCASE, r.id",
    ).all<RepositoryRow>().await().results.map {
        RepositorySummary(it.id, it.gcNAME, it.gcAddr, it.gcCITY, it.gcCTRY, it.sources)
    }

/** A new repository, or the change of one: its name and its first address (added, changed, or removed when empty); its id */
internal suspend fun saveRepository(db: D1Database, edit: RepositoryEdit, changed: String, userId: Int? = null): Int {
    repositoryProblem(edit)?.let { badRequest(it.english) }
    val name = edit.name.trim()
    val address = listOf(edit.address.trim().orNone(), edit.city.trim().orNone(), edit.country.trim().orNone())
    val hasAddress = address.any { it != null }
    val history = History(userId, changed)
    val statements = mutableListOf<SqlStatement>()
    val id = edit.id
    val repository = id ?: nextId(db, S.REPO.name)
    val newAddress = listOf(
        SqlStatement("INSERT INTO ${S.ADDR.name} (gcAddr, gcCITY, gcCTRY, gcCHAN) VALUES (?, ?, ?, ?)", address + changed),
        SqlStatement(
            "INSERT INTO ${S.LINK_REPO_ADDR.name} (repo_id, addr_id) VALUES (?, (SELECT max(id) FROM ${S.ADDR.name}))",
            listOf(repository),
        ),
    )
    if (id == null) {
        statements += SqlStatement(
            "INSERT INTO ${S.REPO.name} (id, xref_id, gcNAME, gcCHAN) VALUES (?, ?, ?, ?)",
            listOf(repository, newXref(db, S.REPO.name, "R", repository), name, changed),
        )
        if (hasAddress) statements += newAddress
        statements += history.inserted(S.REPO, repository, null)
    } else {
        val old = repositories(db).firstOrNull { it.id == id } ?: conflict("The repository was changed meanwhile: reload it")
        val oldAddress = listOf(old.address.orNone(), old.city.orNone(), old.country.orNone())
        val fields = changedFields("name" to (name != old.name.orNone()), "address" to (address != oldAddress)) ?: return id
        statements += SqlStatement("UPDATE ${S.REPO.name} SET gcNAME = ?, gcCHAN = ? WHERE id = ?", listOf(name, changed, id))
        if (address != oldAddress) {
            val addressId = ids(db, "SELECT addr_id AS id FROM ${S.LINK_REPO_ADDR.name} WHERE repo_id = ? ORDER BY id LIMIT 1", id).firstOrNull()
            statements += when {
                addressId == null -> newAddress
                // The link goes; a trigger deletes the address
                !hasAddress -> listOf(SqlStatement("DELETE FROM ${S.LINK_REPO_ADDR.name} WHERE repo_id = ? AND addr_id = ?", listOf(id, addressId)))
                else -> listOf(
                    SqlStatement("UPDATE ${S.ADDR.name} SET gcAddr = ?, gcCITY = ?, gcCTRY = ?, gcCHAN = ? WHERE id = ?", address + listOf(changed, addressId)),
                )
            }
        }
        statements += history.updated(S.REPO, id, fields)
    }
    run(db, statements)
    return repository
}

/** Deletes a repository that no source names, with its addresses */
internal suspend fun deleteRepository(db: D1Database, id: Int, changed: String, userId: Int? = null) {
    if (ids(db, "SELECT id FROM ${S.REPO.name} WHERE id = ?", id).isEmpty()) conflict("The repository was changed meanwhile: reload it")
    if (count(db, "SELECT count(*) AS n FROM ${S.RCIT.name} WHERE repo_id = ?", id) > 0) badRequest(EditProblem.REPOSITORY_USED.english)
    run(
        db,
        listOf(
            // The links go first: triggers delete what they own
            SqlStatement("DELETE FROM ${S.LINK_REPO_ADDR.name} WHERE repo_id = ?", listOf(id)),
            SqlStatement("DELETE FROM ${S.LINK_REPO_REFN.name} WHERE repo_id = ?", listOf(id)),
            SqlStatement("DELETE FROM ${S.LINK_REPO_OTHER.name} WHERE repo_id = ?", listOf(id)),
            SqlStatement("DELETE FROM ${S.REPO.name} WHERE id = ?", listOf(id)),
        ) + unusedStatements() + History(userId, changed).deleted(S.REPO, id),
    )
}

private suspend fun run(db: D1Database, statements: List<SqlStatement>) {
    db.batch(statements.map { db.prepare(it.sql).bind(*it.args.toTypedArray()) }.toTypedArray()).await()
}
