package org.barend.aitona.config

import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.Env
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.media.maxMediaBytes
import web.http.Response

/** POST /config: the settings of the service for the apps; public, as there are no secrets in them */
suspend fun handleConfig(call: Call): Response = jsonResponse(serviceConfig(call.env))

/** All settings the apps get: one place to add a new one */
fun serviceConfig(env: Env): ServiceConfig = ServiceConfig(
    maxMediaBytes = maxMediaBytes(env),
    hasNotes = env.HAS_NOTES != false,
    hasSources = env.HAS_SOURCES != false,
    hasDocuments = env.HAS_DOCUMENTS != false,
    hasGedcom = env.HAS_GEDCOM != false,
)
