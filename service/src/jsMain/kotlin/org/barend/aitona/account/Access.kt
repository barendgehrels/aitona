package org.barend.aitona.account

import org.barend.aitona.authentication.AccessTokenCheck
import org.barend.aitona.authentication.verifyAccessToken
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_PERMISSION
import org.barend.aitona.foundation.ERROR_CODE_SESSION_EXPIRED
import org.barend.aitona.foundation.ERROR_CODE_TOKEN_VALIDITY
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.hasImportToken
import org.barend.aitona.foundation.isTreePublic
import org.barend.aitona.foundation.nowSeconds
import org.barend.aitona.foundation.requireDb

/**
 * The user of the bearer token: a valid access token, and an active row with its id. No row, a
 * blocked one, or a token of before the last new password is a 401 with SESSION_EXPIRED: the app
 * logs out.
 */
suspend fun requireUser(call: Call): User {
    call.user?.let { return it }
    val token = call.token ?: throw ServiceException(ERROR_CODE_TOKEN_VALIDITY, "Not authorized", 401)
    val valid = when (val check = verifyAccessToken(token, tokenSecrets(call.env), nowSeconds())) {
        is AccessTokenCheck.Valid -> check
        is AccessTokenCheck.Invalid -> {
            console.warn("Invalid access token: ${check.reason}")
            throw ServiceException(ERROR_CODE_TOKEN_VALIDITY, "Invalid token", 401)
        }
    }
    // A token of before a new password counts as logged out: a reset is what follows a compromise
    val user = findUser(requireDb(call.env), valid.userId)
        ?.takeIf { it.status == USER_STATUS_ACTIVE && valid.issuedAt >= it.tokensValidAfter }
        ?: throw ServiceException(ERROR_CODE_SESSION_EXPIRED, "No access", 401)
    call.user = user
    return user
}

/** The user, who must have [permission]: else a 403 with PERMISSION. */
suspend fun requirePermission(call: Call, permission: Permission): User {
    val user = requireUser(call)
    if (permission !in user.permissions) {
        throw ServiceException(ERROR_CODE_PERMISSION, "Not allowed", 403)
    }
    return user
}

/** Reading the tree, its details and its media: a user with [permission] (or anyone, with TREE_PUBLIC). */
suspend fun requireReader(call: Call, permission: Permission) {
    if (isTreePublic(call.env)) return
    requirePermission(call, permission)
}

/** Changing the data: the CLI with the IMPORT_TOKEN, or a user with [permission]. */
suspend fun requireImportTokenOr(call: Call, permission: Permission) {
    if (hasImportToken(call)) return
    requirePermission(call, permission)
}
