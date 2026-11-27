package org.barend.aitona.foundation

import kotlinx.serialization.Serializable

/**
 * The body of every error answer of the service. The app decides on [code] and [detail], never on
 * the message. [detail]: for PASSWORD_RULES, the name of the PasswordProblem.
 */
@Serializable
data class ErrorBody(val code: Int, val errorMessage: String, val detail: String? = null)

// General. A new code goes at the end of its group.
const val ERROR_CODE_GENERAL = 1                // 400, 404, 405, 413, 500
const val ERROR_CODE_ENVIRONMENT = 4            // 500, 503: a var, secret or binding is missing

// Accounts: the blueprint's codes, as far as used, and Aitona's own from 116 on
const val ERROR_CODE_REFRESH_TOKEN = 101        // 400: the refresh failed
const val ERROR_CODE_SESSION_EXPIRED = 102      // 400, 401: the app logs out (the only code that does)
const val ERROR_CODE_TOKEN_VALIDITY = 103       // 401: the token is missing or invalid
const val ERROR_CODE_SEND_MAIL = 104            // 502: an email could not be sent
const val ERROR_CODE_LOGIN = 106                // 400: a wrong email address or password
const val ERROR_CODE_CHANGE_PASSWORD = 107      // 400: the current password was wrong
const val ERROR_CODE_TOO_MANY_REQUESTS = 114    // 429: over a rate limit
const val ERROR_CODE_PERMISSION = 116           // 403: a user without the permission the call needs
const val ERROR_CODE_INVITE = 117               // 400: an invite or user change that is refused
const val ERROR_CODE_NO_ACCESS = 118            // 403: a right password, but the user is blocked
const val ERROR_CODE_MEDIA_LINK = 119           // 403: a media link that is expired or wrongly signed
const val ERROR_CODE_PASSWORD_LINK = 120        // 400: the token of an email's link is unknown, used or expired
const val ERROR_CODE_PASSWORD_RULES = 121       // 400: a new password breaks a rule; detail is the PasswordProblem
const val ERROR_CODE_EDIT_CONFLICT = 122        // 409: the data changed since the app loaded it: reload
