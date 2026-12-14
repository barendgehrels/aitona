package org.barend.aitona.foundation

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise
import org.barend.aitona.account.User
import org.barend.aitona.cloudflare.ExecutionContext
import web.http.Request
import web.url.URL

/** Everything a handler gets. Adding something later changes Call, not every handler. */
class Call(val request: Request, val url: URL, val env: Env, val ctx: ExecutionContext, val token: String?) {
    /** The user of the bearer token, once per call, filled by requireUser. */
    internal var user: User? = null

    /** The client's address, set by Cloudflare: the key of the limiters per IP. */
    val clientIp: String get() = request.headers.get("CF-Connecting-IP") ?: "unknown"
}

/**
 * Work that goes on after the answer (waitUntil), so that neither the answer nor its time depends
 * on it. A failure is only logged, as [what].
 */
@OptIn(DelicateCoroutinesApi::class)
fun Call.afterResponse(what: String, work: suspend () -> Unit) {
    // Unconfined, always: the runtime cancels continuations scheduled across requests
    ctx.waitUntil(GlobalScope.promise(Dispatchers.Unconfined) {
        try {
            work()
        } catch (e: Throwable) {
            console.error("$what failed: ${e.message}")
        }
    })
}
