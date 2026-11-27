package org.barend.aitona.account

import org.barend.aitona.foundation.ApiException
import org.barend.aitona.foundation.ERROR_CODE_CHANGE_PASSWORD
import org.barend.aitona.foundation.ERROR_CODE_LOGIN
import org.barend.aitona.foundation.ERROR_CODE_NO_ACCESS
import org.barend.aitona.foundation.ERROR_CODE_PASSWORD_RULES
import org.barend.aitona.foundation.ERROR_CODE_TOO_MANY_REQUESTS
import org.barend.aitona.foundation.UiText
import org.barend.aitona.foundation.uiText
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.error_current_password_wrong
import org.barend.aitona.resources.error_login
import org.barend.aitona.resources.error_no_access
import org.barend.aitona.resources.error_too_many_requests
import org.barend.aitona.resources.password_not_allowed
import org.barend.aitona.resources.password_rules_hint
import org.barend.aitona.resources.password_too_easy
import org.barend.aitona.resources.password_too_long
import org.barend.aitona.resources.password_too_short

/** What a refused password means for the user; the same texts as the password pages. */
fun passwordProblemText(problem: PasswordProblem): UiText = when (problem) {
    PasswordProblem.TOO_SHORT -> uiText(Res.string.password_too_short, PASSWORD_MIN_LENGTH)
    PasswordProblem.TOO_LONG -> uiText(Res.string.password_too_long, PASSWORD_MAX_LENGTH)
    PasswordProblem.TOO_COMMON, PasswordProblem.PERSONAL -> uiText(Res.string.password_too_easy)
}

/** The rules, under a field for a new password. */
val PASSWORD_RULES_HINT: UiText = uiText(Res.string.password_rules_hint, PASSWORD_MIN_LENGTH)

/**
 * The text for an account call's failure, decided on the code (and detail), never on the
 * service's message; null for a failure the account screens don't know: the MessageStore's text.
 */
fun accountErrorText(error: Throwable): UiText? {
    if (error !is ApiException) return null
    return when (error.code) {
        ERROR_CODE_LOGIN -> uiText(Res.string.error_login)
        ERROR_CODE_NO_ACCESS -> uiText(Res.string.error_no_access)
        ERROR_CODE_TOO_MANY_REQUESTS -> uiText(Res.string.error_too_many_requests)
        ERROR_CODE_CHANGE_PASSWORD -> uiText(Res.string.error_current_password_wrong)
        ERROR_CODE_PASSWORD_RULES ->
            PasswordProblem.entries.firstOrNull { it.name == error.detail }?.let { passwordProblemText(it) }
                ?: uiText(Res.string.password_not_allowed)
        else -> null
    }
}
