package org.barend.aitona.account

import org.barend.aitona.authentication.TOKEN_SECRET_MIN_LENGTH
import org.barend.aitona.authentication.passwordIterations
import org.barend.aitona.foundation.ENV_PUBLIC_URL
import org.barend.aitona.foundation.ENV_TOKEN_SECRET
import org.barend.aitona.foundation.ERROR_CODE_ENVIRONMENT
import org.barend.aitona.foundation.Env
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.requireEnv

// The account settings from the vars and secrets.

/** The secrets that sign and check access tokens: the current one first, then the previous one. */
fun tokenSecrets(env: Env): List<String> {
    val secrets = listOfNotNull(requireEnv(env.TOKEN_SECRET, ENV_TOKEN_SECRET), env.TOKEN_SECRET_PREVIOUS?.takeIf { it.isNotBlank() })
    if (secrets.any { it.length < TOKEN_SECRET_MIN_LENGTH }) {
        console.error("TOKEN_SECRET or TOKEN_SECRET_PREVIOUS is shorter than $TOKEN_SECRET_MIN_LENGTH characters")
        throw ServiceException(ERROR_CODE_ENVIRONMENT, "Configuration error", 500)
    }
    return secrets
}

fun publicUrl(env: Env): String = requireEnv(env.PUBLIC_URL, ENV_PUBLIC_URL).trimEnd('/')

fun siteName(env: Env): String = env.SITE_NAME?.takeIf { it.isNotBlank() } ?: "de stamboom"

/** The PBKDF2 iterations of new password hashes. */
fun passwordIterations(env: Env): Int = passwordIterations(env.PASSWORD_ITERATIONS)
