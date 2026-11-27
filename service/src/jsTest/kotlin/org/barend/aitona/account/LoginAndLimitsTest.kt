package org.barend.aitona.account

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise
import org.barend.aitona.foundation.ERROR_CODE_ENVIRONMENT
import org.barend.aitona.foundation.ERROR_CODE_TOO_MANY_REQUESTS
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.requireWithinLimit
import org.barend.aitona.testing.fakeRateLimiter
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith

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
}
