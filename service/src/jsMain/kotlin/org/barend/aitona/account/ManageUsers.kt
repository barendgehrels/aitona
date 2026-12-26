package org.barend.aitona.account

import kotlinx.coroutines.await
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_INVITE
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.foundation.requireWithinLimit
import web.http.Response

/** GET /users: all users, for the administrator. */
suspend fun handleUsers(call: Call): Response {
    requirePermission(call, Permission.MANAGE_USERS)
    return jsonResponse(UsersResponse(allUsers(requireDb(call.env)).map { it.toInfo() }))
}

/**
 * POST /users/invite: a new user, without a password, and the email with the link to choose one.
 * The first administrator is invited otherwise (FirstAdmin.kt).
 */
suspend fun handleInvite(call: Call): Response {
    val db = requireDb(call.env)
    val inviter = requirePermission(call, Permission.MANAGE_USERS)
    requireWithinLimit(call.env.ACCOUNT_LIMITER, "ACCOUNT_LIMITER", "invite:${inviter.id}")
    val body = call.decodeBody<InviteRequest>()
    val email = normalizedEmail(body.email)
    val name = body.name.trim()
    if (!isEmailValid(email)) throw ServiceException(ERROR_CODE_INVITE, "Invalid email address", 400)
    if (!isUserNameValid(name)) throw ServiceException(ERROR_CODE_INVITE, "Invalid name", 400)
    if (findUserByEmail(db, email) != null) throw ServiceException(ERROR_CODE_INVITE, "Invited already", 400)

    val user = insertInvitedUser(db, email, name, body, inviter.id)
    console.log("User ${user.id} invited by ${inviter.id}")
    sendInvite(call, user, inviter)
    return jsonResponse(user.toInfo())
}

/** A new invite token, and the email with its link; [inviter]: null for the first administrator. */
internal suspend fun sendInvite(call: Call, user: User, inviter: User?) {
    val token = createPasswordToken(requireDb(call.env), user.id, TokenPurpose.INVITE)
        ?: throw IllegalStateException("No invite token for user ${user.id}")
    val workerUrl = workerUrl(call.env)
    val template = loadTemplate(call.env, TEMPLATE_INVITE_MAIL, user.language)
    val link = passwordLink(workerUrl, PAGE_INVITE, token, template.language)
    sendMail(call.env, workerUrl, inviteMail(template, user.email, user.name, inviter?.name, inviter?.email, siteName(call.env), link), MailKind.INVITE)
}

/** POST /users/update: name, permissions, blocking and unblocking. */
suspend fun handleUpdateUser(call: Call): Response {
    val admin = requirePermission(call, Permission.MANAGE_USERS)
    val body = call.decodeBody<UpdateUserRequest>()
    val db = requireDb(call.env)
    val user = findUser(db, body.id) ?: throw ServiceException(ERROR_CODE_INVITE, "No such user", 404)
    val updated = updatedUser(user, body, admin.id, countActiveAdministrators(db))
    if (!updateUser(db, updated, oldStatus = user.status)) {
        throw ServiceException(ERROR_CODE_INVITE, "The user changed meanwhile: reload and try again", 409)
    }
    if (updated.status == USER_STATUS_BLOCKED && user.status != USER_STATUS_BLOCKED) {
        // Blocked: logged out everywhere, and the link of an email no longer works
        db.batch(arrayOf(
            deleteSessionsStatement(db, user.id), deletePasswordTokensStatement(db, user.id), deleteUploadTokensStatement(db, user.id),
        )).await()
        console.log("User ${user.id} blocked by ${admin.id}")
    }
    return jsonResponse(updated.toInfo())
}

/**
 * The user with the changes of [request] by administrator [adminId]. An administrator cannot
 * block themselves or take away their own is_admin, and no change may leave no active
 * administrator ([activeAdmins]: how many there are now). Unblocking gives the status from
 * before: active once activated, else invited.
 */
fun updatedUser(user: User, request: UpdateUserRequest, adminId: Int, activeAdmins: Int): User {
    val name = request.name?.trim()
    if (name != null && !isUserNameValid(name)) throw ServiceException(ERROR_CODE_INVITE, "Invalid name", 400)
    val status = when (request.status) {
        null -> user.status
        USER_STATUS_BLOCKED -> USER_STATUS_BLOCKED
        USER_STATUS_ACTIVE -> if (user.activatedAt != null) USER_STATUS_ACTIVE else USER_STATUS_INVITED
        else -> throw ServiceException(ERROR_CODE_INVITE, "Invalid status", 400)
    }
    val language = request.language?.let { languageCode(it) ?: "" } ?: user.language
    val isAdmin = request.isAdmin ?: user.isAdmin
    if (user.id == adminId && (status == USER_STATUS_BLOCKED || !isAdmin)) {
        throw ServiceException(ERROR_CODE_INVITE, "Not for yourself", 400)
    }
    val updated = user.copy(
        name = name ?: user.name,
        mayEdit = request.mayEdit ?: user.mayEdit,
        mayUploadMedia = request.mayUploadMedia ?: user.mayUploadMedia,
        isAdmin = isAdmin,
        status = status,
        language = language,
    )
    if (user.isActiveAdmin && !updated.isActiveAdmin && activeAdmins <= 1) {
        throw ServiceException(ERROR_CODE_INVITE, "The last administrator", 400)
    }
    return updated
}

/** POST /users/resend: the invite again, with a new link, for an invited user only. */
suspend fun handleResend(call: Call): Response {
    val admin = requirePermission(call, Permission.MANAGE_USERS)
    requireWithinLimit(call.env.ACCOUNT_LIMITER, "ACCOUNT_LIMITER", "invite:${admin.id}")
    val body = call.decodeBody<ResendRequest>()
    val db = requireDb(call.env)
    val user = findUser(db, body.id) ?: throw ServiceException(ERROR_CODE_INVITE, "No such user", 404)
    if (user.status != USER_STATUS_INVITED) throw ServiceException(ERROR_CODE_INVITE, "Not invited", 400)
    // The email names who invited them first; the administrator who sends it again otherwise
    sendInvite(call, user, user.invitedBy?.let { findUser(db, it) } ?: admin)
    return jsonResponse(EmptyResponse())
}

/**
 * Why administrator [adminId] may not delete [user], or null: not themselves, nor the last active
 * administrator ([activeAdmins]: how many there are now).
 */
fun deletionProblem(user: User, adminId: Int, activeAdmins: Int): String? = when {
    user.id == adminId -> "Not for yourself"
    user.isActiveAdmin && activeAdmins <= 1 -> "The last administrator"
    else -> null
}

/** POST /users/delete: removes the user, their sessions and their links. */
suspend fun handleDeleteUser(call: Call): Response {
    val admin = requirePermission(call, Permission.MANAGE_USERS)
    val body = call.decodeBody<DeleteUserRequest>()
    val db = requireDb(call.env)
    val user = findUser(db, body.id) ?: throw ServiceException(ERROR_CODE_INVITE, "No such user", 404)
    deletionProblem(user, admin.id, countActiveAdministrators(db))?.let { throw ServiceException(ERROR_CODE_INVITE, it, 400) }
    if (!deleteUser(db, user.id, user.status)) {
        throw ServiceException(ERROR_CODE_INVITE, "The user changed meanwhile: reload and try again", 409)
    }
    console.log("User ${user.id} deleted by ${admin.id}")
    return jsonResponse(EmptyResponse())
}
