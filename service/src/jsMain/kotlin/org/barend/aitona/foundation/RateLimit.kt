package org.barend.aitona.foundation

import kotlinx.coroutines.await
import org.barend.aitona.cloudflare.RateLimiter
import org.barend.aitona.cloudflare.rateLimitOptions

/** Over the limit is a 429; a missing binding is a 503, not a pass. */
suspend fun requireWithinLimit(limiter: RateLimiter?, name: String, key: String) {
    if (limiter == null) {
        console.error("Missing binding $name")
        throw ServiceException(ERROR_CODE_ENVIRONMENT, "Service unavailable", 503)
    }
    val outcome = limiter.limit(rateLimitOptions(key)).await()
    if (!outcome.success) throw ServiceException(ERROR_CODE_TOO_MANY_REQUESTS, "Too many requests", 429)
}

/** A limiter per IP address (login, account mails). */
suspend fun requireWithinIpLimit(call: Call, limiter: RateLimiter?, name: String) =
    requireWithinLimit(limiter, name, ipLimitKey(call.clientIp))

/**
 * A limiter per user, after their token was checked (call.user); per IP address without one
 * (a public tree). [what] keeps the uses of one limiter apart ("export").
 */
suspend fun requireWithinCallerLimit(call: Call, limiter: RateLimiter?, name: String, what: String) =
    requireWithinLimit(limiter, name, "$what:" + (call.user?.let { "user:${it.id}" } ?: ipLimitKey(call.clientIp)))

/**
 * The key of an IP address in a limit: an IPv4 address as it is (also when written as IPv6,
 * "::ffff:203.0.113.7"), an IPv6 address by its /64 prefix, the part one subscriber has (else
 * each of its addresses would have a limit of its own).
 */
fun ipLimitKey(ip: String): String {
    if (':' !in ip) return ip
    if ('.' in ip) return ip.substringAfterLast(':')
    val halves = ip.lowercase().split("::", limit = 2)
    val head = halves[0].split(':').filter { it.isNotEmpty() }
    val tail = halves.getOrNull(1)?.split(':')?.filter { it.isNotEmpty() }.orEmpty()
    val groups = if (halves.size == 2) head + List((8 - head.size - tail.size).coerceAtLeast(0)) { "0" } + tail else head
    return groups.take(4).joinToString(":") { it.trimStart('0').ifEmpty { "0" } } + "::/64"
}
