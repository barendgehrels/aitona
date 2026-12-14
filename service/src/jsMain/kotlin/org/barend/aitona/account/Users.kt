package org.barend.aitona.account

import kotlinx.coroutines.await
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.foundation.nowSeconds
import org.barend.aitona.importer.Schema

private val USERS = Schema.USERS.name
private val SESSIONS = Schema.SESSIONS.name
private val UPLOAD_TOKENS = Schema.UPLOAD_TOKENS.name
private val LOGIN_FAILURES = Schema.LOGIN_FAILURES.name

/** A row of ai_users, as D1 returns it. */
private external interface UserRow {
    val id: Int
    val email: String
    val name: String?
    val password_hash: String?
    val may_edit: Int?
    val may_upload_media: Int?
    val is_admin: Int?
    val status: String
    val invited_by: Int?
    val created_at: String
    val activated_at: String?
    val last_login_at: String?
    val tokens_valid_after: Int?
    val language: String?
}

/** A user, as the service works with it. [passwordHash] never leaves the service. */
data class User(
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
    val invitedBy: Int? = null,
    val passwordHash: String? = null,
    /** Access tokens issued before this (Unix seconds) are refused: those of before a new password. */
    val tokensValidAfter: Long = 0,
    /** The language of their emails: "nl", or empty for the default */
    val language: String = "",
) {
    val permissions: Set<Permission> get() = permissionsOf(mayEdit, mayUploadMedia, isAdmin)

    val isActiveAdmin: Boolean get() = isAdmin && status == USER_STATUS_ACTIVE

    fun toInfo() = UserInfo(id, email, name, mayEdit, mayUploadMedia, isAdmin, status, createdAt, activatedAt, lastLoginAt, language)

    override fun toString() = "User($id, $status)"   // no address or hash in a log
}

private fun UserRow.toUser() = User(
    id = id, email = email, name = name.orEmpty(),
    mayEdit = may_edit == 1, mayUploadMedia = may_upload_media == 1, isAdmin = is_admin == 1,
    status = status, createdAt = created_at, activatedAt = activated_at, lastLoginAt = last_login_at,
    invitedBy = invited_by, passwordHash = password_hash, tokensValidAfter = (tokens_valid_after ?: 0).toLong(),
    language = language.orEmpty(),
)

private fun Boolean.toDb(): Int = if (this) 1 else 0

suspend fun findUserByEmail(db: D1Database, email: String): User? =
    db.prepare("SELECT * FROM $USERS WHERE email = ?").bind(normalizedEmail(email)).first<UserRow>().await()?.toUser()

suspend fun findUser(db: D1Database, id: Int): User? =
    db.prepare("SELECT * FROM $USERS WHERE id = ?").bind(id).first<UserRow>().await()?.toUser()

suspend fun allUsers(db: D1Database): List<User> =
    db.prepare("SELECT * FROM $USERS ORDER BY name COLLATE NOCASE, email").all<UserRow>().await()
        .results.map { it.toUser() }

private external interface CountRow {
    val n: Int
}

/** The administrators who can log in: invited or blocked ones don't count. */
suspend fun countActiveAdministrators(db: D1Database): Int =
    db.prepare("SELECT COUNT(*) AS n FROM $USERS WHERE is_admin = 1 AND status = ?")
        .bind(USER_STATUS_ACTIVE).first<CountRow>().await()?.n ?: 0

suspend fun insertInvitedUser(db: D1Database, email: String, name: String, request: InviteRequest, invitedBy: Int?): User {
    db.prepare(
        """INSERT INTO $USERS (email, name, may_edit, may_upload_media, is_admin, status, invited_by, created_at, language)
           VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?)""",
    ).bind(
        normalizedEmail(email), name, request.mayEdit.toDb(), request.mayUploadMedia.toDb(),
        request.isAdmin.toDb(), USER_STATUS_INVITED, invitedBy, nowIso(), languageCode(request.language),
    ).run().await()
    return findUserByEmail(db, email) ?: throw IllegalStateException("User row missing after its insert")
}

/**
 * A new password for user [userId], only while their status is [expectedStatus]; false when it
 * isn't (blocked meanwhile, say). An invited user becomes active. Access tokens issued before
 * now stop working, and all sessions and upload tokens end, in the same transaction. Locks after
 * wrong passwords end: the email with the link proved the address.
 */
suspend fun replacePassword(db: D1Database, userId: Int, expectedStatus: String, passwordHash: String): Boolean {
    val results = db.batch(arrayOf(
        db.prepare(
            """UPDATE $USERS SET password_hash = ?, tokens_valid_after = ?,
                 activated_at = CASE WHEN status = ? THEN ? ELSE activated_at END,
                 status = CASE WHEN status = ? THEN ? ELSE status END
               WHERE id = ? AND status = ?""",
        ).bind(
            passwordHash, nowSeconds().toInt(), USER_STATUS_INVITED, nowIso(), USER_STATUS_INVITED, USER_STATUS_ACTIVE,
            userId, expectedStatus,
        ),
        // Only when the update above happened: the hash is new, with its own salt
        db.prepare("DELETE FROM $SESSIONS WHERE user_id = ? AND EXISTS (SELECT 1 FROM $USERS WHERE id = ? AND password_hash = ?)")
            .bind(userId, userId, passwordHash),
        // The upload tokens too: one got with a stolen password must not outlive the reset
        db.prepare("DELETE FROM $UPLOAD_TOKENS WHERE user_id = ? AND EXISTS (SELECT 1 FROM $USERS WHERE id = ? AND password_hash = ?)")
            .bind(userId, userId, passwordHash),
        db.prepare("DELETE FROM $LOGIN_FAILURES WHERE user_id = ? AND EXISTS (SELECT 1 FROM $USERS WHERE id = ? AND password_hash = ?)")
            .bind(userId, userId, passwordHash),
    )).await()
    return results[0].meta.changes == 1
}

/**
 * User [userId] without a password, sessions, upload tokens or access tokens: who wants in again
 * needs the link of an email (an invite).
 */
suspend fun forgetPassword(db: D1Database, userId: Int) {
    db.batch(arrayOf(
        db.prepare("UPDATE $USERS SET password_hash = NULL, tokens_valid_after = ? WHERE id = ?").bind(nowSeconds().toInt(), userId),
        deleteSessionsStatement(db, userId),
        deleteUploadTokensStatement(db, userId),
        db.prepare("DELETE FROM $LOGIN_FAILURES WHERE user_id = ?").bind(userId),
    )).await()
}

/** The same password with other settings (iterations): the tokens and sessions stay. */
suspend fun rehashPassword(db: D1Database, userId: Int, oldHash: String, newHash: String) {
    db.prepare("UPDATE $USERS SET password_hash = ? WHERE id = ? AND password_hash = ?")
        .bind(newHash, userId, oldHash).run().await()
}

/** Every login and refresh. */
suspend fun touchLogin(db: D1Database, id: Int) {
    db.prepare("UPDATE $USERS SET last_login_at = ? WHERE id = ?").bind(nowIso(), id).run().await()
}

/** In a WHERE: another user than the one bound is an active administrator */
private val ANOTHER_ACTIVE_ADMIN = "(SELECT COUNT(*) FROM $USERS WHERE is_admin = 1 AND status = '$USER_STATUS_ACTIVE' AND id <> ?) > 0"

/**
 * Writes [user]'s name, permissions and status, only while the status is still [oldStatus], and
 * only while there stays an active administrator (checked in the same statement, so two
 * administrators who demote each other at once can't both succeed); false otherwise.
 */
suspend fun updateUser(db: D1Database, user: User, oldStatus: String): Boolean =
    db.prepare(
        """UPDATE $USERS SET name = ?, may_edit = ?, may_upload_media = ?, is_admin = ?, status = ?, language = ?
           WHERE id = ? AND status = ?
             AND (? = 1 OR is_admin = 0 OR status <> '$USER_STATUS_ACTIVE' OR $ANOTHER_ACTIVE_ADMIN)""",
    ).bind(
        user.name, user.mayEdit.toDb(), user.mayUploadMedia.toDb(), user.isAdmin.toDb(), user.status, user.language, user.id, oldStatus,
        user.isActiveAdmin.toDb(), user.id,
    ).run().await().meta.changes == 1

/**
 * Removes user [id] (with the same [status] as read), their sessions and their links; whom they
 * invited keep their account, without an inviter. False when the user changed meanwhile, or was
 * the last active administrator (checked in the same statement, see updateUser): then nothing
 * else goes either.
 */
suspend fun deleteUser(db: D1Database, id: Int, status: String): Boolean {
    val gone = "NOT EXISTS (SELECT 1 FROM $USERS WHERE id = ?)"
    val results = db.batch(arrayOf(
        db.prepare(
            """DELETE FROM $USERS WHERE id = ? AND status = ?
               AND (is_admin = 0 OR status <> '$USER_STATUS_ACTIVE' OR $ANOTHER_ACTIVE_ADMIN)""",
        ).bind(id, status, id),
        db.prepare("DELETE FROM $SESSIONS WHERE user_id = ? AND $gone").bind(id, id),
        db.prepare("DELETE FROM ${Schema.PASSWORD_TOKENS.name} WHERE user_id = ? AND $gone").bind(id, id),
        db.prepare("DELETE FROM $UPLOAD_TOKENS WHERE user_id = ? AND $gone").bind(id, id),
        db.prepare("DELETE FROM $LOGIN_FAILURES WHERE user_id = ? AND $gone").bind(id, id),
        db.prepare("UPDATE $USERS SET invited_by = NULL WHERE invited_by = ? AND $gone").bind(id, id),
    )).await()
    return results.first().meta.changes == 1
}
