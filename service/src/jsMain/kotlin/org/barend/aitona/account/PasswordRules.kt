package org.barend.aitona.account

import org.barend.aitona.authentication.PasswordCheck
import org.barend.aitona.authentication.checkPassword
import org.barend.aitona.foundation.ERROR_CODE_PASSWORD_RULES
import org.barend.aitona.foundation.Env
import org.barend.aitona.foundation.ServiceException

// Checking a password and the rules of a new one, the same for every endpoint.

/** What a new password must not be: the user's address and name, and the site's name. */
fun personalWords(env: Env, user: User): List<String> = listOf(user.email, user.name, siteName(env))

/** A new password that breaks a rule: PASSWORD_RULES, with the rule's name as detail. */
fun requirePasswordRules(env: Env, user: User, password: String) {
    passwordProblem(password, personalWords(env, user), commonPasswords())?.let {
        throw ServiceException(ERROR_CODE_PASSWORD_RULES, "The password breaks a rule", 400, detail = it.name)
    }
}

/**
 * Checks [password] against [user]'s hash, in about the same time whether or not the user exists
 * or has a password. A password longer than any allowed one never matches, and isn't hashed.
 */
suspend fun verifyPassword(env: Env, user: User?, password: String): PasswordCheck =
    if (password.length > PASSWORD_MAX_LENGTH) {
        PasswordCheck(matches = false, needsRehash = false)
    } else {
        checkPassword(password, user?.passwordHash, passwordIterations(env))
    }
