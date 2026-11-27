package org.barend.aitona.foundation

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
