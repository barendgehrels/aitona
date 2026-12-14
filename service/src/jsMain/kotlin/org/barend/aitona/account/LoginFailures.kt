package org.barend.aitona.account

import kotlinx.coroutines.await
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.isoIn
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.importer.Schema

private val LOGIN_FAILURES = Schema.LOGIN_FAILURES.name

/** Wrong passwords from one network before a lock (of a minute, then doubling) */
const val FREE_LOGIN_FAILURES = 10

const val MAX_LOGIN_LOCK_SECONDS = 24L * 3600

/** How long logging in is refused after [failures] wrong passwords in a row: 0 for the first few */
fun loginLockSeconds(failures: Int): Long =
    if (failures < FREE_LOGIN_FAILURES) 0 else minOf(60L shl minOf(failures - FREE_LOGIN_FAILURES, 20), MAX_LOGIN_LOCK_SECONDS)

private external interface LoginFailureRow {
    val failures: Int
    val locked_until: String?
}

/**
 * Whether user [userId] may not try a password from [network] now, after too many wrong ones
 * from there. Someone else's guessing doesn't lock the member out of their own network. A
 * [userId] of 0 (no such user) is read all the same, so the time doesn't tell who exists.
 */
suspend fun isLoginLocked(db: D1Database, userId: Int, network: String, nowIso: String = nowIso()): Boolean =
    db.prepare("SELECT failures, locked_until FROM $LOGIN_FAILURES WHERE user_id = ? AND network = ?")
        .bind(userId, network).first<LoginFailureRow>().await()
        ?.locked_until?.let { it > nowIso } == true

/**
 * One more wrong password of user [userId] from [network], and the lock that follows from it.
 * Counted in SQL, and a lock is only ever moved forward, so parallel requests can't shorten it.
 */
suspend fun countLoginFailure(db: D1Database, userId: Int, network: String): Int {
    val now = nowIso()
    val failures = db.prepare(
        """INSERT INTO $LOGIN_FAILURES (user_id, network, failures, updated_at) VALUES (?, ?, 1, ?)
           ON CONFLICT (user_id, network) DO UPDATE SET failures = failures + 1, updated_at = excluded.updated_at
           RETURNING failures, locked_until""",
    ).bind(userId, network, now).first<LoginFailureRow>().await()?.failures ?: return 0
    val seconds = loginLockSeconds(failures)
    if (seconds > 0) {
        val lockedUntil = isoIn(seconds)
        db.prepare("UPDATE $LOGIN_FAILURES SET locked_until = MAX(COALESCE(locked_until, ''), ?) WHERE user_id = ? AND network = ?")
            .bind(lockedUntil, userId, network).run().await()
        console.warn("User $userId locked from one network until $lockedUntil after $failures wrong passwords")
    }
    return failures
}

/** A good password from [network]: the count from there starts again */
suspend fun clearLoginFailures(db: D1Database, userId: Int, network: String) {
    db.prepare("DELETE FROM $LOGIN_FAILURES WHERE user_id = ? AND network = ?").bind(userId, network).run().await()
}
