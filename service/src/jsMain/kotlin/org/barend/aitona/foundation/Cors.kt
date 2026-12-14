package org.barend.aitona.foundation

/** The local web app (wasmJsBrowserDevelopmentRun): allowed by a worker that runs locally too. */
const val LOCAL_WEB_ORIGIN = "http://localhost:8080"

/** The origins of ALLOWED_ORIGIN, without a trailing slash. */
fun allowedOrigins(allowedOrigin: String?): List<String> =
    allowedOrigin.orEmpty().split(',').map { it.trim().trimEnd('/') }.filter { it.isNotEmpty() }

/**
 * The value of Access-Control-Allow-Origin: the request's own origin, if it is one of ours: the
 * worker's own [workerOrigin] (the web apps it serves itself), one in ALLOWED_ORIGIN, or the
 * local web app while the worker runs locally (wrangler dev) too. Null without an Origin (the
 * native apps) or for an origin that isn't ours.
 */
fun corsOrigin(origin: String?, allowedOrigin: String?, workerOrigin: String? = null): String? {
    if (origin.isNullOrEmpty()) return null
    val normalized = origin.trimEnd('/')
    val isLocalApp = normalized == LOCAL_WEB_ORIGIN && workerOrigin != null && isLocalOrigin(workerOrigin)
    return normalized.takeIf { it == workerOrigin || isLocalApp || it in allowedOrigins(allowedOrigin) }
}

private fun isLocalOrigin(origin: String): Boolean =
    origin.substringAfter("://").substringBefore(':').substringBefore('/') in setOf("localhost", "127.0.0.1", "[::1]")
