package org.barend.aitona.account

import kotlinx.serialization.Serializable

// The account endpoints (docs/ACCOUNTS-PLAN.md). The access token goes as bearer token, never in a
// body; it is called idToken, as in the blueprint.

@Serializable
data class LoginRequest(val email: String, val password: String)

@Serializable
data class RefreshTokenRequest(val refreshToken: String)

@Serializable
data class PasswordResetRequest(val email: String)

/** With the user's access token as bearer token; [currentPassword] is checked too. */
@Serializable
data class ChangePasswordRequest(val currentPassword: String, val password: String)

// The pages of the links in the emails: accepting an invite, and a new password

/** The token of the link (after #token= in its URL). */
@Serializable
data class TokenRequest(val token: String)

/** Who the link is for; [invitedBy]: the inviter's name, for an invite by a user. */
@Serializable
data class TokenInfo(val name: String, val email: String, val invitedBy: String? = null)

@Serializable
data class SetPasswordRequest(val token: String, val password: String)

/** The answer of every call that gives tokens: who the user is, and what they may do. */
@Serializable
data class AccountResponse(
    val idToken: String,
    val refreshToken: String,
    val email: String,
    val name: String,
    @Serializable(with = PermissionSetSerializer::class)
    val permissions: Set<Permission>,
)

@Serializable
data class MeResponse(
    val email: String,
    val name: String,
    @Serializable(with = PermissionSetSerializer::class)
    val permissions: Set<Permission>,
)

// Managing users (MANAGE_USERS)

const val USER_STATUS_INVITED = "invited"
const val USER_STATUS_ACTIVE = "active"
const val USER_STATUS_BLOCKED = "blocked"

@Serializable
data class UserInfo(
    val id: Int,
    val email: String,
    val name: String,
    val mayEdit: Boolean,
    val mayUploadMedia: Boolean,
    val isAdmin: Boolean,
    val status: String,
    val createdAt: String,
    val activatedAt: String? = null,
    val lastLoginAt: String? = null,
    /** The language of their emails ("nl"); empty for the default */
    val language: String = "",
)

@Serializable
data class UsersResponse(val users: List<UserInfo>)

@Serializable
data class InviteRequest(
    val email: String,
    val name: String,
    val mayEdit: Boolean = false,
    val mayUploadMedia: Boolean = false,
    val isAdmin: Boolean = false,
    /** The language of the emails and the password page ("nl"); empty for the default */
    val language: String = "",
)

/** Only what is given changes. status: active or blocked; language: empty for the default. */
@Serializable
data class UpdateUserRequest(
    val id: Int,
    val name: String? = null,
    val mayEdit: Boolean? = null,
    val mayUploadMedia: Boolean? = null,
    val isAdmin: Boolean? = null,
    val status: String? = null,
    val language: String? = null,
)

@Serializable
data class ResendRequest(val id: Int)

/** Removes the user, their sessions and their links; not oneself, nor the last active administrator. */
@Serializable
data class DeleteUserRequest(val id: Int)

const val PATH_USERS = "users"
const val PATH_USERS_INVITE = "users/invite"
const val PATH_USERS_UPDATE = "users/update"
const val PATH_USERS_RESEND = "users/resend"
const val PATH_USERS_DELETE = "users/delete"

/** The answer of the calls without one (the emails). */
@Serializable
class EmptyResponse

// The first administrator: invited by the address of FIRST_ADMIN_EMAIL, while there is no active one

const val PATH_FIRST_ADMIN = "first_admin"
const val PATH_FIRST_ADMIN_INVITE = "first_admin/invite"

/** Whether the login screen offers to send the invite to the administrator */
@Serializable
data class FirstAdminResponse(val isNeeded: Boolean)

/** [language]: of the app that asks, for the email ("nl"); empty for the default */
@Serializable
data class FirstAdminRequest(val language: String = "")

// Uploading media with the CLI: a short-lived token instead of a login

const val PATH_UPLOAD_TOKEN = "upload_token"

/** The CLI's environment variable with the upload token: not an option, so not in the shell history */
const val UPLOAD_TOKEN_VARIABLE = "AITONA_UPLOAD_TOKEN"

/** The token (as bearer token of /media/missing, /media and /person/media) and when it ends (ISO 8601) */
@Serializable
data class UploadTokenResponse(val token: String, val expiresAt: String)
