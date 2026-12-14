package org.barend.aitona.account

import org.barend.aitona.foundation.NetworkClient
import org.barend.aitona.foundation.Session
import org.barend.aitona.foundation.SessionStore
import org.barend.aitona.foundation.toSession

interface AccountGateway {
    suspend fun logIn(email: String, password: String): Result<Session>

    /** The email with a link for a new password. Always succeeds, whether or not the address is known. */
    suspend fun resetPassword(email: String): Result<Unit>

    /** New tokens: the user's other sessions end. */
    suspend fun changePassword(currentPassword: String, password: String): Result<Session>

    /** Whether there is no active administrator, and the service can invite the configured one */
    suspend fun isFirstAdminNeeded(): Result<Boolean>

    /** The invite to the configured administrator's address, in [language] ("nl") */
    suspend fun inviteFirstAdmin(language: String): Result<Unit>
}

class CloudAccountGateway(private val session: SessionStore) : AccountGateway {
    override suspend fun logIn(email: String, password: String): Result<Session> =
        NetworkClient.postJson<LoginRequest, AccountResponse>("login", LoginRequest(email, password))
            .map { it.toSession() }

    override suspend fun resetPassword(email: String): Result<Unit> =
        NetworkClient.postJson<PasswordResetRequest, EmptyResponse>("password_reset", PasswordResetRequest(email))
            .map { }

    override suspend fun changePassword(currentPassword: String, password: String): Result<Session> =
        session.withIdToken { idToken ->
            NetworkClient.postJson<ChangePasswordRequest, AccountResponse>(
                "change_password", ChangePasswordRequest(currentPassword, password), idToken
            ).map { it.toSession() }
        }

    override suspend fun isFirstAdminNeeded(): Result<Boolean> =
        NetworkClient.getJson<FirstAdminResponse>(PATH_FIRST_ADMIN).map { it.isNeeded }

    override suspend fun inviteFirstAdmin(language: String): Result<Unit> =
        NetworkClient.postJson<FirstAdminRequest, EmptyResponse>(PATH_FIRST_ADMIN_INVITE, FirstAdminRequest(language)).map { }
}
