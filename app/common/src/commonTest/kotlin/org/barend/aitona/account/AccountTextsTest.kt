package org.barend.aitona.account

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.password_not_allowed
import org.barend.aitona.foundation.uiText
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import org.barend.aitona.foundation.ApiException
import org.barend.aitona.foundation.ERROR_CODE_GENERAL
import org.barend.aitona.foundation.ERROR_CODE_PASSWORD_RULES

class AccountTextsTest {
    @Test
    fun passwordRulesAreDecidedOnTheDetail() {
        val error = ApiException(ERROR_CODE_PASSWORD_RULES, "whatever the service says", 400, PasswordProblem.TOO_SHORT.name)
        assertEquals(passwordProblemText(PasswordProblem.TOO_SHORT), accountErrorText(error))
        val unknown = ApiException(ERROR_CODE_PASSWORD_RULES, "x", 400, "SOMETHING_NEW")
        assertEquals(uiText(Res.string.password_not_allowed), accountErrorText(unknown))
    }

    @Test
    fun otherFailuresAreLeftToTheMessageStore() {
        assertNull(accountErrorText(ApiException(ERROR_CODE_GENERAL, "x", 500)))
        assertNull(accountErrorText(Exception("offline")))
    }
}
