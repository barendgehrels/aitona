package org.barend.aitona.account

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise
import org.barend.aitona.authentication.hashPassword
import org.barend.aitona.foundation.ERROR_CODE_ENVIRONMENT
import org.barend.aitona.foundation.ERROR_CODE_LOGIN
import org.barend.aitona.foundation.ERROR_CODE_TOO_MANY_REQUESTS
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.requireWithinLimit
import org.barend.aitona.testing.TestContext
import org.barend.aitona.testing.fakeD1
import org.barend.aitona.testing.fakeRateLimiter
import org.barend.aitona.testing.testCall
import org.barend.aitona.testing.testEnv
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

@OptIn(DelicateCoroutinesApi::class)
class LoginAndLimitsTest {
    private fun user(status: String) = User(1, "a@b.nl", "A", false, false, false, status, "2026-12-03T12:00:00.000Z")

    @Test
    fun loginTellsNothingWithoutTheRightPassword() {
        // No user, an invited user without a password, a blocked user with a wrong password: alike
        assertEquals(LoginOutcome.WRONG, loginOutcome(null, passwordMatches = false))
        assertEquals(LoginOutcome.WRONG, loginOutcome(user(USER_STATUS_INVITED), passwordMatches = false))
        assertEquals(LoginOutcome.WRONG, loginOutcome(user(USER_STATUS_BLOCKED), passwordMatches = false))
        assertEquals(LoginOutcome.BLOCKED, loginOutcome(user(USER_STATUS_BLOCKED), passwordMatches = true))
        assertEquals(LoginOutcome.OK, loginOutcome(user(USER_STATUS_ACTIVE), passwordMatches = true))
    }

    @Test
    fun limiterCountsPerKey() = GlobalScope.promise {
        val limiter = fakeRateLimiter(2)
        requireWithinLimit(limiter, "L", "a")
        requireWithinLimit(limiter, "L", "a")
        requireWithinLimit(limiter, "L", "b")
        val e = assertFailsWith<ServiceException> { requireWithinLimit(limiter, "L", "a") }
        assertEquals(ERROR_CODE_TOO_MANY_REQUESTS, e.code)
        assertEquals(429, e.status)
    }

    @Test
    fun missingLimiterRefusesInsteadOfPassing() = GlobalScope.promise {
        val e = assertFailsWith<ServiceException> { requireWithinLimit(null, "L", "a") }
        assertEquals(ERROR_CODE_ENVIRONMENT, e.code)
        assertEquals(503, e.status)
    }

    @Test
    fun aLockShutsOutOnlyTheGuessersNetwork() = GlobalScope.promise {
        val db = fakeD1()
        val env = testEnv(db)
        val context = TestContext()
        val user = insertInvitedUser(db, "john@example.com", "John", InviteRequest("john@example.com", "John"), null)
        assertTrue(replacePassword(db, user.id, USER_STATUS_INVITED, hashPassword("grandpa came from Dover", 10_000)))
        fun login(password: String, ip: String) =
            testCall(env, "/login", """{"email":"john@example.com","password":"$password"}""", ip, context)

        repeat(FREE_LOGIN_FAILURES) {
            val e = assertFailsWith<ServiceException> { handleLogin(login("a wrong password", "2001:db8:1:2::5")) }
            assertEquals(ERROR_CODE_LOGIN, e.code)
            context.finish()
        }
        // Locked from there, even with the right password, also from another address of that /64
        val locked = assertFailsWith<ServiceException> { handleLogin(login("grandpa came from Dover", "2001:db8:1:2::6")) }
        assertEquals(ERROR_CODE_LOGIN, locked.code)
        // Not from the member's own network; and their good login starts their own count again
        assertFailsWith<ServiceException> { handleLogin(login("a wrong password", "198.51.100.7")) }
        context.finish()
        assertTrue(isLoginLocked(db, user.id, "2001:db8:1:2::/64"))
        assertEquals(200, handleLogin(login("grandpa came from Dover", "198.51.100.7")).status)
        assertEquals(1, countLoginFailure(db, user.id, "198.51.100.7"))
    }

    @Test
    fun theShippedListOfCommonPasswordsIsRead() {
        // From the directory the tests run in (under build/) up to the repository
        val text: String = js(
            """
            (function () {
              var fs = require('fs'), path = require('path'), dir = process.cwd();
              while (!fs.existsSync(path.join(dir, 'service/passwords/common-passwords.txt'))) dir = path.dirname(dir);
              return fs.readFileSync(path.join(dir, 'service/passwords/common-passwords.txt'), 'utf8');
            })()
            """,
        ).unsafeCast<String>()
        val passwords = parseCommonPasswords(text)
        assertTrue("wachtwoord" in passwords)
        assertTrue(passwords.none { it.startsWith("#") || it.isBlank() || it != it.lowercase() })
    }
}
