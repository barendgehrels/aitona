package org.barend.aitona.testing

import kotlinx.coroutines.await
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.cloudflare.ExecutionContext
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.Env
import web.http.Request
import web.url.URL
import kotlin.js.Promise

/** An Env for handler tests: [db], generous limiters, a token secret and the fewest iterations. */
fun testEnv(db: D1Database): Env {
    val env: dynamic = js("{}")
    env.DB = db
    env.LOGIN_LIMITER = fakeRateLimiter(1000)
    env.TOKEN_SECRET = "a-token-secret-of-at-least-thirty-two-characters"
    env.PASSWORD_ITERATIONS = "10000"
    return env.unsafeCast<Env>()
}

/** The ExecutionContext of a test: keeps what goes on after the answer, for [finish] */
class TestContext {
    private val work = mutableListOf<Promise<*>>()

    val context: ExecutionContext = run {
        val ctx: dynamic = js("{}")
        ctx.waitUntil = { promise: Promise<*> -> work.add(promise) }
        ctx.unsafeCast<ExecutionContext>()
    }

    /** Waits for the work after the answers so far */
    suspend fun finish() {
        work.toList().forEach { it.await() }
        work.clear()
    }
}

/** A POST of JSON [body] to [path] from [ip], with bearer [token] when given. */
fun testCall(env: Env, path: String, body: String, ip: String, context: TestContext = TestContext(), token: String? = null): Call {
    val url = "https://service.example.com$path"
    val init: dynamic = js("{}")
    init.method = "POST"
    init.body = body
    val headers: dynamic = js("{}")
    headers["Content-Type"] = "application/json"
    headers["CF-Connecting-IP"] = ip
    init.headers = headers
    val request: Request = js("new Request(url, init)").unsafeCast<Request>()
    return Call(request, URL(url), env, context.context, token)
}
