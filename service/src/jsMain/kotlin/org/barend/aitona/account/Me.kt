package org.barend.aitona.account

import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.jsonResponse
import web.http.Response

/** POST /me: who the user is, and what they may do. */
suspend fun handleMe(call: Call): Response {
    val user = requireUser(call)
    return jsonResponse(MeResponse(user.email, user.name, user.permissions))
}
