package org.barend.aitona.person

import kotlinx.coroutines.await
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requireReader
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_GENERAL
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.foundation.serviceJson
import org.barend.aitona.foundation.textResponse
import org.barend.aitona.importer.PersonQuery
import web.http.Response
import kotlin.js.Promise

/** One row of PersonQuery: the individual as JSON text. */
private external interface PersonRow {
    val person: String?
}

/**
 * POST /person with core's PersonRequest: the details of one individual (core's PersonResponse).
 * Like /tree: SQLite builds the JSON, for a user with VIEW.
 */
suspend fun handlePerson(call: Call): Response {
    requireReader(call, Permission.VIEW)
    val text = (call.request.asDynamic().text() as Promise<String>).await()
    val request = runCatching { serviceJson.decodeFromString<PersonRequest>(text) }
        .getOrElse { throw ServiceException(ERROR_CODE_GENERAL, "Invalid request", 400) }
    return personResponse(requireDb(call.env), request.id)
}

/** The details of individual [id] as core's PersonResponse, built by SQLite; a 404 for an unknown id */
internal suspend fun personResponse(db: D1Database, id: Int): Response {
    val row = db.prepare(PersonQuery.SQL).bind(id).first<PersonRow>().await()
    val json = row?.person ?: throw ServiceException(ERROR_CODE_GENERAL, "No such individual", 404)
    return textResponse(json, "application/json")
}
