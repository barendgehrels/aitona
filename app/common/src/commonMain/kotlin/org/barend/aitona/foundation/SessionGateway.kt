package org.barend.aitona.foundation

import org.barend.aitona.account.AccountResponse
import org.barend.aitona.account.EmptyResponse
import org.barend.aitona.account.RefreshTokenRequest

/** The calls the SessionStore makes itself. */
interface SessionGateway {
    /** New tokens: the refresh token is used up, only the answer's works after this. */
    suspend fun refresh(refreshToken: String): Result<Session>

    /** Ends the session at the service. */
    suspend fun logOut(refreshToken: String): Result<Unit>
}

class CloudSessionGateway : SessionGateway {
    override suspend fun refresh(refreshToken: String): Result<Session> =
        NetworkClient.postJson<RefreshTokenRequest, AccountResponse>("refresh_token", RefreshTokenRequest(refreshToken))
            .map { it.toSession() }

    override suspend fun logOut(refreshToken: String): Result<Unit> =
        NetworkClient.postJson<RefreshTokenRequest, EmptyResponse>("logout", RefreshTokenRequest(refreshToken))
            .map { }
}
