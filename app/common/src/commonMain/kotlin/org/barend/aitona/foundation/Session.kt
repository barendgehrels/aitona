package org.barend.aitona.foundation

import kotlinx.serialization.Serializable
import org.barend.aitona.account.AccountResponse
import org.barend.aitona.account.Permission

/** The session as the app keeps it, in local storage too. All null: logged out. */
@Serializable
data class Session(
    val idToken: String? = null,
    val refreshToken: String? = null,
    val email: String? = null,
    val name: String? = null,
    /** What the user may do, as the service said at the last login or refresh: for menus only */
    val permissions: Set<Permission> = emptySet(),
) {
    val hasSession: Boolean get() = idToken != null
}

fun AccountResponse.toSession() = Session(idToken, refreshToken, email, name, permissions)
