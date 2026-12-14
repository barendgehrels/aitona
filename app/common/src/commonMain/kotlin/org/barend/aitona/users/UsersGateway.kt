package org.barend.aitona.users

import org.barend.aitona.account.DeleteUserRequest
import org.barend.aitona.account.EmptyResponse
import org.barend.aitona.account.InviteRequest
import org.barend.aitona.account.PATH_USERS
import org.barend.aitona.account.PATH_USERS_DELETE
import org.barend.aitona.account.PATH_USERS_INVITE
import org.barend.aitona.account.PATH_USERS_RESEND
import org.barend.aitona.account.PATH_USERS_UPDATE
import org.barend.aitona.account.ResendRequest
import org.barend.aitona.account.UpdateUserRequest
import org.barend.aitona.account.UserInfo
import org.barend.aitona.account.UsersResponse
import org.barend.aitona.foundation.NetworkClient
import org.barend.aitona.foundation.SessionStore

/** Managing the users, for an administrator (MANAGE_USERS) */
interface UsersGateway {
    suspend fun users(): Result<List<UserInfo>>

    /** A new user, and the email with the link to choose a password */
    suspend fun invite(request: InviteRequest): Result<UserInfo>

    suspend fun update(request: UpdateUserRequest): Result<UserInfo>

    /** The invite email again, with a new link */
    suspend fun resend(id: Int): Result<Unit>

    suspend fun delete(id: Int): Result<Unit>
}

class CloudUsersGateway(private val session: SessionStore) : UsersGateway {
    override suspend fun users(): Result<List<UserInfo>> = session.withIdToken { idToken ->
        NetworkClient.getJson<UsersResponse>(PATH_USERS, idToken).map { it.users }
    }

    override suspend fun invite(request: InviteRequest): Result<UserInfo> = session.withIdToken { idToken ->
        NetworkClient.postJson<InviteRequest, UserInfo>(PATH_USERS_INVITE, request, idToken)
    }

    override suspend fun update(request: UpdateUserRequest): Result<UserInfo> = session.withIdToken { idToken ->
        NetworkClient.postJson<UpdateUserRequest, UserInfo>(PATH_USERS_UPDATE, request, idToken)
    }

    override suspend fun resend(id: Int): Result<Unit> = session.withIdToken { idToken ->
        NetworkClient.postJson<ResendRequest, EmptyResponse>(PATH_USERS_RESEND, ResendRequest(id), idToken).map { }
    }

    override suspend fun delete(id: Int): Result<Unit> = session.withIdToken { idToken ->
        NetworkClient.postJson<DeleteUserRequest, EmptyResponse>(PATH_USERS_DELETE, DeleteUserRequest(id), idToken).map { }
    }
}
