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
        val upload = createUploadToken(db, user.id)
        assertTrue(replacePassword(db, user.id, USER_STATUS_ACTIVE, "hash-2"))
        val n = db.prepare("SELECT COUNT(*) AS n FROM ${Schema.SESSIONS.name}").first<dynamic>().await().n.unsafeCast<Int>()
        assertEquals(0, n)
        assertNull(uploadTokenUser(db, upload.token, now))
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

    @Test
    fun twoAdministratorsCantRemoveEachOtherAtOnce() = GlobalScope.promise {
        val db = fakeD1()
        suspend fun admin(email: String): User {
            val user = insertInvitedUser(db, email, "Admin", InviteRequest(email, "Admin", isAdmin = true), null)
            assertTrue(replacePassword(db, user.id, USER_STATUS_INVITED, "hash-$email"))
            return assertNotNull(findUser(db, user.id))
        }
        val mary = admin("mary@example.com")
        val peter = admin("peter@example.com")
        // Both read two administrators; the second change finds itself the last one
        createSession(db, mary.id)
        assertTrue(updateUser(db, peter.copy(isAdmin = false), USER_STATUS_ACTIVE))
        assertFalse(updateUser(db, mary.copy(status = USER_STATUS_BLOCKED), USER_STATUS_ACTIVE))
        assertFalse(deleteUser(db, mary.id, USER_STATUS_ACTIVE))
        assertEquals(1, countActiveAdministrators(db))
        // A refused delete leaves everything of the user, their sessions too
        val sessions: dynamic = db.prepare("SELECT COUNT(*) AS n FROM ai_sessions WHERE user_id = ?").bind(mary.id).first<Any>().await()
        assertEquals(1, sessions.n as Int)
        // Not the last one: a name changes all the same
        assertTrue(updateUser(db, mary.copy(name = "Mary"), USER_STATUS_ACTIVE))
        // Peter, no longer an administrator, can go
        assertTrue(deleteUser(db, peter.id, USER_STATUS_ACTIVE))
    }

    @Test
    fun deletingAUserRemovesTheirLinksAndKeepsWhomTheyInvited() = GlobalScope.promise {
        val db = fakeD1()
        val inviter = invited(db)
        val other = insertInvitedUser(db, "c@example.com", "C", InviteRequest("c@example.com", "C", language = "nl"), inviter.id)
        assertEquals("nl", other.language)
        val token = assertNotNull(createPasswordToken(db, inviter.id, TokenPurpose.INVITE))
        // Read as invited, but changed meanwhile: nothing happens
        assertFalse(deleteUser(db, inviter.id, USER_STATUS_ACTIVE))
        assertNotNull(findUser(db, inviter.id))
        assertTrue(deleteUser(db, inviter.id, USER_STATUS_INVITED))
        assertNull(findUser(db, inviter.id))
        assertNull(findPasswordToken(db, token))
        assertNull(assertNotNull(findUser(db, other.id)).invitedBy)
    }

    @Test
    fun theLanguageIsStoredOnUpdate() = GlobalScope.promise {
        val db = fakeD1()
        val user = invited(db)
        assertEquals("", user.language)
        val updated = updatedUser(user, UpdateUserRequest(user.id, language = "nl-BE"), adminId = 99, activeAdmins = 1)
        assertTrue(updateUser(db, updated, user.status))
        assertEquals("nl", assertNotNull(findUser(db, user.id)).language)
        assertEquals("", updatedUser(updated, UpdateUserRequest(user.id, language = ""), 99, 1).language)
    }

    @Test
    fun uploadTokensWorkForAFewHoursAndEndWithTheirUser() = GlobalScope.promise {
        val db = fakeD1()
        val user = invited(db)
        val first = createUploadToken(db, user.id)
        assertTrue(first.token.startsWith(UPLOAD_TOKEN_PREFIX))
        assertEquals(user.id, uploadTokenUser(db, first.token, now))
        assertNull(uploadTokenUser(db, first.token, first.expiresAt))   // expired
        assertNull(uploadTokenUser(db, first.token.removePrefix(UPLOAD_TOKEN_PREFIX), now))
        // A new one replaces it
        val second = createUploadToken(db, user.id)
        assertNull(uploadTokenUser(db, first.token, now))
        assertEquals(user.id, uploadTokenUser(db, second.token, now))
        assertTrue(deleteUser(db, user.id, USER_STATUS_INVITED))
        assertNull(uploadTokenUser(db, second.token, now))
    }

    @Test
    fun tooManyWrongPasswordsLockUntilANewPassword() = GlobalScope.promise {
        assertEquals(0, loginLockSeconds(FREE_LOGIN_FAILURES - 1))
        assertEquals(60, loginLockSeconds(FREE_LOGIN_FAILURES))
        assertEquals(120, loginLockSeconds(FREE_LOGIN_FAILURES + 1))
        assertEquals(MAX_LOGIN_LOCK_SECONDS, loginLockSeconds(FREE_LOGIN_FAILURES + 100))

        val db = fakeD1()
        val user = invited(db)
        val home = "198.51.100.7"
        val guesser = "2001:db8:1:2::/64"
        assertTrue(replacePassword(db, user.id, USER_STATUS_INVITED, "hash-1"))
        repeat(FREE_LOGIN_FAILURES - 1) { countLoginFailure(db, user.id, guesser) }
        assertFalse(isLoginLocked(db, user.id, guesser, now))
        assertEquals(FREE_LOGIN_FAILURES, countLoginFailure(db, user.id, guesser))
        assertTrue(isLoginLocked(db, user.id, guesser, now))
        assertFalse(isLoginLocked(db, user.id, guesser, "2999-01-01T00:00:00.000Z"))   // over then
        // Only the guesser's network: the member still logs in from their own
        assertFalse(isLoginLocked(db, user.id, home, now))
        // A good password from there starts the count from there again
        countLoginFailure(db, user.id, home)
        clearLoginFailures(db, user.id, home)
        assertEquals(1, countLoginFailure(db, user.id, home))
        assertTrue(isLoginLocked(db, user.id, guesser, now))
        // A new password ends every lock and count of the user
        assertTrue(replacePassword(db, user.id, USER_STATUS_ACTIVE, "hash-2"))
        assertFalse(isLoginLocked(db, user.id, guesser, now))
        assertEquals(1, countLoginFailure(db, user.id, home))
        // An unknown user is never locked
        assertFalse(isLoginLocked(db, 0, guesser, now))
    }

    @Test
    fun aNewPasswordIsNoCommonOne() {
        js("globalThis.AITONA_COMMON_PASSWORDS = '# a comment\\nsummertime\\nPassword\\n'")
        val user = User(1, "a@b.nl", "A", false, false, false, USER_STATUS_ACTIVE, now)
        val env = js("{}").unsafeCast<org.barend.aitona.foundation.Env>()
        val e = kotlin.test.assertFailsWith<org.barend.aitona.foundation.ServiceException> {
            requirePasswordRules(env, user, "Summertime2026!!")
        }
        assertEquals(PasswordProblem.TOO_COMMON.name, e.detail)
        kotlin.test.assertFailsWith<org.barend.aitona.foundation.ServiceException> { requirePasswordRules(env, user, "password123") }
        requirePasswordRules(env, user, "summer evenings in Dover")
    }
}
