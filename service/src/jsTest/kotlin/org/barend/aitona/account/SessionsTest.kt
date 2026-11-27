package org.barend.aitona.account

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.await
import kotlinx.coroutines.promise
import org.barend.aitona.authentication.tokenHash
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.importer.Schema
import org.barend.aitona.testing.fakeD1
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull

@OptIn(DelicateCoroutinesApi::class)
class SessionsTest {
    private val now = "2026-12-03T12:00:00.000Z"
    private val minuteAgo = "2026-12-03T11:59:00.000Z"

    private fun session(rotatedAt: String = "2026-12-03T11:00:00.000Z", expiresAt: String = "2027-06-01T00:00:00.000Z") =
        Session(1, 2, tokenHash = "current", previousHash = "previous", rotatedAt = rotatedAt, expiresAt = expiresAt)

    @Test
    fun refreshDecisions() {
        assertEquals(RefreshDecision.ROTATE, refreshDecision(session(), "current", now, minuteAgo))
        assertEquals(RefreshDecision.RETRY, refreshDecision(session(rotatedAt = "2026-12-03T11:59:30.000Z"), "previous", now, minuteAgo))
        // The edge of the minute still counts as a retry
        assertEquals(RefreshDecision.RETRY, refreshDecision(session(rotatedAt = minuteAgo), "previous", now, minuteAgo))
        assertEquals(RefreshDecision.STOLEN, refreshDecision(session(), "previous", now, minuteAgo))
        assertEquals(RefreshDecision.UNKNOWN, refreshDecision(session(), "made-up", now, minuteAgo))
        assertEquals(RefreshDecision.EXPIRED, refreshDecision(session(expiresAt = now), "current", now, minuteAgo))
    }

    @Test
    fun refreshTokenHasTheSessionId() {
        val token = assertNotNull(parseRefreshToken("12.abc_-"))
        assertEquals(12, token.sessionId)
        assertEquals("abc_-", token.secret)
        assertNull(parseRefreshToken("abc"))
        assertNull(parseRefreshToken("0.abc"))
        assertNull(parseRefreshToken("x.abc"))
        assertNull(parseRefreshToken("12."))
        assertNull(parseRefreshToken("12.a.b"))
        assertNull(parseRefreshToken("1." + "a".repeat(REFRESH_TOKEN_MAX_LENGTH)))
    }

    private suspend fun userWithSession(db: D1Database): Pair<User, String> {
        val user = insertInvitedUser(db, "a@b.nl", "A", InviteRequest("a@b.nl", "A"), null)
        db.prepare("UPDATE ${Schema.USERS.name} SET status = ? WHERE id = ?").bind(USER_STATUS_ACTIVE, user.id).run().await()
        return user to createSession(db, user.id)
    }

    private fun parse(token: String) = assertNotNull(parseRefreshToken(token))

    private suspend fun sessionCount(db: D1Database): Int =
        db.prepare("SELECT COUNT(*) AS n FROM ${Schema.SESSIONS.name}").first<dynamic>().await().n.unsafeCast<Int>()

    private suspend fun endTheGraceMinute(db: D1Database) {
        db.prepare("UPDATE ${Schema.SESSIONS.name} SET rotated_at = ?").bind("2000-01-01T00:00:00.000Z").run().await()
    }

    @Test
    fun refreshRotatesAndARetryReplacesAgain() = GlobalScope.promise {
        val db = fakeD1()
        val (_, t0) = userWithSession(db)
        val (t1, _) = refreshSession(db, parse(t0))
        assertNotEquals(t0, t1)
        // The answer got lost: t0 again, within the minute
        val (t2, _) = refreshSession(db, parse(t0))
        assertNotEquals(t1, t2)
        val (t3, _) = refreshSession(db, parse(t2))
        assertEquals(parse(t0).sessionId, parse(t3).sessionId)
    }

    @Test
    fun previousTokenAfterTheMinuteEndsTheSession() = GlobalScope.promise {
        val db = fakeD1()
        val (_, t0) = userWithSession(db)
        val (t1, _) = refreshSession(db, parse(t0))
        endTheGraceMinute(db)
        assertFailsWith<ServiceException> { refreshSession(db, parse(t0)) }
        assertEquals(0, sessionCount(db))
        assertFailsWith<ServiceException> { refreshSession(db, parse(t1)) }
    }

    @Test
    fun thiefWhoRetriesWithinTheMinuteIsCaughtAfterIt() = GlobalScope.promise {
        val db = fakeD1()
        val (_, t0) = userWithSession(db)
        val (t1, _) = refreshSession(db, parse(t0))   // the owner
        refreshSession(db, parse(t0))                  // a thief with t0, within the minute
        endTheGraceMinute(db)
        // The owner comes back with t1, the replaced token: the session ends, for the thief too
        assertFailsWith<ServiceException> { refreshSession(db, parse(t1)) }
        assertEquals(0, sessionCount(db))
    }

    @Test
    fun madeUpSecretChangesNothing() = GlobalScope.promise {
        val db = fakeD1()
        val (_, t0) = userWithSession(db)
        assertFailsWith<ServiceException> { refreshSession(db, RefreshToken(parse(t0).sessionId, "made-up")) }
        assertEquals(1, sessionCount(db))
        refreshSession(db, parse(t0))
    }

    @Test
    fun staleRotationChangesNothing() = GlobalScope.promise {
        val db = fakeD1()
        val (_, t0) = userWithSession(db)
        val stale = assertNotNull(findSession(db, parse(t0).sessionId))
        refreshSession(db, parse(t0))
        // A parallel refresh read the session before the rotation above: its write is refused
        assertNull(rotateSession(db, stale, RefreshDecision.ROTATE))
        assertEquals(tokenHash(parse(t0).secret), findSession(db, stale.id)?.previousHash)
    }

    @Test
    fun blockedUserLosesTheSession() = GlobalScope.promise {
        val db = fakeD1()
        val (user, t0) = userWithSession(db)
        db.prepare("UPDATE ${Schema.USERS.name} SET status = ? WHERE id = ?").bind(USER_STATUS_BLOCKED, user.id).run().await()
        assertFailsWith<ServiceException> { refreshSession(db, parse(t0)) }
        assertEquals(0, sessionCount(db))
    }
}
