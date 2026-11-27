package org.barend.aitona.account

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.await
import kotlinx.coroutines.promise
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.importer.Schema
import org.barend.aitona.testing.fakeD1
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

@OptIn(DelicateCoroutinesApi::class)
class LinksTest {
    private val now = "2026-12-03T12:00:00.000Z"

    private fun token(purpose: TokenPurpose? = TokenPurpose.INVITE, expiresAt: String = "2026-12-10T00:00:00.000Z") =
        PasswordToken(1, 2, purpose, "2026-12-01T00:00:00.000Z", expiresAt)

    private fun user(status: String) = User(2, "a@b.nl", "A", false, false, false, status, now)

    @Test
    fun linkWorksForItsPurposeItsTimeAndItsUsersStatus() {
        val invited = user(USER_STATUS_INVITED)
        val active = user(USER_STATUS_ACTIVE)
        assertNull(linkProblem(token(), invited, TokenPurpose.INVITE, now))
        assertNull(linkProblem(token(TokenPurpose.RESET), active, TokenPurpose.RESET, now))
        assertEquals("unknown", linkProblem(null, invited, TokenPurpose.INVITE, now))
        assertEquals("another purpose", linkProblem(token(TokenPurpose.RESET), invited, TokenPurpose.INVITE, now))
        assertEquals("another purpose", linkProblem(token(null), invited, TokenPurpose.INVITE, now))
        assertEquals("expired", linkProblem(token(expiresAt = now), invited, TokenPurpose.INVITE, now))
        assertEquals("no user", linkProblem(token(), null, TokenPurpose.INVITE, now))
        assertEquals("user is blocked", linkProblem(token(), user(USER_STATUS_BLOCKED), TokenPurpose.INVITE, now))
        assertEquals("user is active", linkProblem(token(), active, TokenPurpose.INVITE, now))
        assertEquals("user is invited", linkProblem(token(TokenPurpose.RESET), invited, TokenPurpose.RESET, now))
    }

    private suspend fun invited(db: D1Database) = insertInvitedUser(db, "a@b.nl", "A", InviteRequest("a@b.nl", "A"), null)

    @Test
    fun linkIsUsedOnceAndOnlyForItsPurpose() = GlobalScope.promise {
        val db = fakeD1()
        val user = invited(db)
        val token = assertNotNull(createPasswordToken(db, user.id, TokenPurpose.INVITE))
        assertNull(consumePasswordToken(db, token, TokenPurpose.RESET))
        assertEquals(user.id, consumePasswordToken(db, token, TokenPurpose.INVITE))
        assertNull(consumePasswordToken(db, token, TokenPurpose.INVITE))
    }

    @Test
    fun newLinkReplacesTheOldOne() = GlobalScope.promise {
        val db = fakeD1()
        val user = invited(db)
        val first = assertNotNull(createPasswordToken(db, user.id, TokenPurpose.INVITE))
        val second = assertNotNull(createPasswordToken(db, user.id, TokenPurpose.INVITE))
        assertNull(findPasswordToken(db, first))
        assertNotNull(findPasswordToken(db, second))
    }

    @Test
    fun resetEmailsKeepTheirInterval() = GlobalScope.promise {
        val db = fakeD1()
        val user = invited(db)
        val first = assertNotNull(createPasswordToken(db, user.id, TokenPurpose.RESET, RESET_INTERVAL_SECONDS))
        // Within the interval: no new token, and the link of the first email keeps working
        assertNull(createPasswordToken(db, user.id, TokenPurpose.RESET, RESET_INTERVAL_SECONDS))
        assertNotNull(findPasswordToken(db, first))
        db.prepare("UPDATE ${Schema.PASSWORD_TOKENS.name} SET created_at = ?").bind("2000-01-01T00:00:00.000Z").run().await()
        assertNotNull(createPasswordToken(db, user.id, TokenPurpose.RESET, RESET_INTERVAL_SECONDS))
    }

    @Test
    fun newPasswordActivatesRevokesAndEndsSessions() = GlobalScope.promise {
        val db = fakeD1()
        val user = invited(db)
        assertTrue(replacePassword(db, user.id, USER_STATUS_INVITED, "hash-1"))
        val active = assertNotNull(findUser(db, user.id))
        assertEquals(USER_STATUS_ACTIVE, active.status)
        assertNotNull(active.activatedAt)
        assertTrue(active.tokensValidAfter > 0)
        createSession(db, user.id)
        assertTrue(replacePassword(db, user.id, USER_STATUS_ACTIVE, "hash-2"))
        val n = db.prepare("SELECT COUNT(*) AS n FROM ${Schema.SESSIONS.name}").first<dynamic>().await().n.unsafeCast<Int>()
        assertEquals(0, n)
        assertEquals(active.activatedAt, findUser(db, user.id)?.activatedAt)
    }

    @Test
    fun noNewPasswordForAUserBlockedMeanwhile() = GlobalScope.promise {
        val db = fakeD1()
        val user = invited(db)
        db.prepare("UPDATE ${Schema.USERS.name} SET status = ? WHERE id = ?").bind(USER_STATUS_BLOCKED, user.id).run().await()
        assertFalse(replacePassword(db, user.id, USER_STATUS_INVITED, "hash"))
        val blocked = assertNotNull(findUser(db, user.id))
        assertEquals(USER_STATUS_BLOCKED, blocked.status)
        assertNull(blocked.passwordHash)
    }

    @Test
    fun updateIsRefusedWhenTheStatusChangedMeanwhile() = GlobalScope.promise {
        val db = fakeD1()
        val user = invited(db)
        // The user accepted their invite after the administrator's screen read the row
        assertTrue(replacePassword(db, user.id, USER_STATUS_INVITED, "hash"))
        assertFalse(updateUser(db, user.copy(name = "B"), oldStatus = USER_STATUS_INVITED))
        assertEquals(USER_STATUS_ACTIVE, findUser(db, user.id)?.status)
        assertTrue(updateUser(db, user.copy(name = "B", status = USER_STATUS_ACTIVE), oldStatus = USER_STATUS_ACTIVE))
        assertEquals("B", findUser(db, user.id)?.name)
    }

    @Test
    fun onlyActiveAdministratorsCount() = GlobalScope.promise {
        val db = fakeD1()
        insertInvitedUser(db, "admin@b.nl", "Admin", InviteRequest("admin@b.nl", "Admin", isAdmin = true), null)
        assertEquals(0, countActiveAdministrators(db))
    }
}
