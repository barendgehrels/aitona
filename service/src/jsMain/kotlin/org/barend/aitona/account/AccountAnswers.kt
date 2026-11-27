package org.barend.aitona.account

import org.barend.aitona.authentication.signAccessToken
import org.barend.aitona.foundation.Env
import org.barend.aitona.foundation.nowSeconds

/** The answer of every account call that gives tokens: a new access token, and [refreshToken]. */
suspend fun accountResponse(env: Env, user: User, refreshToken: String): AccountResponse {
    val accessToken = signAccessToken(tokenSecrets(env).first(), user.id, nowSeconds())
    return AccountResponse(accessToken, refreshToken, user.email, user.name, user.permissions)
}
