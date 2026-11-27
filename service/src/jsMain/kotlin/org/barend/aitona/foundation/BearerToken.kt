package org.barend.aitona.foundation

/** The token of "Authorization: Bearer <token>", or null. */
fun bearerToken(authorization: String?): String? =
    authorization?.trim()?.takeIf { it.startsWith("Bearer ", ignoreCase = true) }
        ?.substring(7)?.trim()?.takeIf { it.isNotEmpty() }

/**
 * Compares a token with the expected one in a time that doesn't depend on where they differ,
 * so the response time gives nothing away.
 */
fun tokenMatches(token: String?, expected: String): Boolean {
    if (token == null || token.length != expected.length) return false
    var difference = 0
    for (i in token.indices) difference = difference or (token[i].code xor expected[i].code)
    return difference == 0
}
