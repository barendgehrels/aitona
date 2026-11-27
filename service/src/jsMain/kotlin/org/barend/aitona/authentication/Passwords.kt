package org.barend.aitona.authentication

// Password hashes (docs/ACCOUNTS-PLAN.md, "Passwords"): PBKDF2-SHA256 with a random salt, stored
// with its settings as "pbkdf2-sha256$<iterations>$<salt>$<hash>", salt and hash in base64url.

private const val SCHEME = "pbkdf2-sha256"
private const val SALT_BYTES = 16
private const val HASH_BYTES = 32

/** The most Workers allow, and the default. */
const val PASSWORD_ITERATIONS_MAX = 100_000

/** A lower number only for a while (the Free plan's CPU limit), never below this. */
const val PASSWORD_ITERATIONS_MIN = 10_000

/** The number of iterations of the PASSWORD_ITERATIONS var: the default without it, and kept within bounds. */
fun passwordIterations(value: String?): Int =
    value?.trim()?.toIntOrNull()?.coerceIn(PASSWORD_ITERATIONS_MIN, PASSWORD_ITERATIONS_MAX) ?: PASSWORD_ITERATIONS_MAX

suspend fun hashPassword(password: String, iterations: Int): String {
    val salt = randomBytes(SALT_BYTES)
    val hash = pbkdf2Sha256(password, salt, iterations, HASH_BYTES)
    return listOf(SCHEME, iterations.toString(), base64Url.encode(salt), base64Url.encode(hash)).joinToString("$")
}

class StoredHash(val iterations: Int, val salt: ByteArray, val hash: ByteArray)

/** The parts of a stored hash; null when it isn't one of ours. */
fun parseStoredHash(stored: String): StoredHash? {
    val parts = stored.split('$')
    if (parts.size != 4 || parts[0] != SCHEME) return null
    val iterations = parts[1].toIntOrNull()?.takeIf { it in PASSWORD_ITERATIONS_MIN..PASSWORD_ITERATIONS_MAX } ?: return null
    val parsed = try {
        StoredHash(iterations, base64Url.decode(parts[2]), base64Url.decode(parts[3]))
    } catch (e: IllegalArgumentException) {
        return null
    }
    // An empty hash would match any password: only our own sizes count
    return parsed.takeIf { it.salt.size == SALT_BYTES && it.hash.size == HASH_BYTES }
}

/** [matches]: the password is right; [needsRehash]: it was hashed with another number of iterations. */
class PasswordCheck(val matches: Boolean, val needsRehash: Boolean)

/**
 * Checks [password] against [stored]. Without a stored hash (no such user, or no password yet)
 * it still hashes once, so the time taken doesn't tell whether the user exists.
 */
suspend fun checkPassword(password: String, stored: String?, iterations: Int): PasswordCheck {
    val parsed = stored?.let { parseStoredHash(it) }
    if (parsed == null) {
        pbkdf2Sha256(password, ByteArray(SALT_BYTES), iterations, HASH_BYTES)
        return PasswordCheck(matches = false, needsRehash = false)
    }
    val hash = pbkdf2Sha256(password, parsed.salt, parsed.iterations, parsed.hash.size)
    val matches = constantTimeEquals(hash, parsed.hash)
    return PasswordCheck(matches, needsRehash = matches && parsed.iterations != iterations)
}
