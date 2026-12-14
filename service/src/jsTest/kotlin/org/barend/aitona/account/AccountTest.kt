package org.barend.aitona.account

import org.barend.aitona.foundation.ServiceException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNull
import kotlin.test.assertTrue

class AccountTest {
    private fun user(
        id: Int = 1, status: String = USER_STATUS_INVITED, isAdmin: Boolean = false, activatedAt: String? = null,
    ) = User(id, "a@b.nl", "A", false, false, isAdmin, status, "2026-11-29T10:00:00.000Z", activatedAt)

    // Updating users

    @Test
    fun updateChangesOnlyWhatIsGiven() {
        val updated = updatedUser(user(id = 2), UpdateUserRequest(2, mayEdit = true), adminId = 1, activeAdmins = 2)
        assertEquals(true, updated.mayEdit)
        assertEquals("A", updated.name)
        assertEquals(false, updated.mayUploadMedia)
    }

    @Test
    fun unblockingGivesTheStatusFromBefore() {
        val neverLoggedIn = user(id = 2, status = USER_STATUS_BLOCKED)
        assertEquals(USER_STATUS_INVITED, updatedUser(neverLoggedIn, UpdateUserRequest(2, status = USER_STATUS_ACTIVE), 1, activeAdmins = 2).status)
        val activated = user(id = 2, status = USER_STATUS_BLOCKED, activatedAt = "2026-11-29T11:00:00.000Z")
        assertEquals(USER_STATUS_ACTIVE, updatedUser(activated, UpdateUserRequest(2, status = USER_STATUS_ACTIVE), 1, activeAdmins = 2).status)
    }

    @Test
    fun administratorCannotLockThemselvesOut() {
        val admin = user(id = 1, isAdmin = true, status = USER_STATUS_ACTIVE)
        assertFailsWith<ServiceException> { updatedUser(admin, UpdateUserRequest(1, status = USER_STATUS_BLOCKED), 1, activeAdmins = 2) }
        assertFailsWith<ServiceException> { updatedUser(admin, UpdateUserRequest(1, isAdmin = false), 1, activeAdmins = 2) }
        // Another administrator may
        assertEquals(false, updatedUser(admin, UpdateUserRequest(1, isAdmin = false), 3, activeAdmins = 2).isAdmin)
    }

    @Test
    fun invalidUpdatesAreRefused() {
        assertFailsWith<ServiceException> { updatedUser(user(), UpdateUserRequest(1, name = " "), 2, activeAdmins = 2) }
        assertFailsWith<ServiceException> { updatedUser(user(), UpdateUserRequest(1, status = "invited"), 2, activeAdmins = 2) }
    }

    @Test
    fun lastActiveAdministratorStays() {
        val other = user(id = 2, isAdmin = true, status = USER_STATUS_ACTIVE)
        assertFailsWith<ServiceException> { updatedUser(other, UpdateUserRequest(2, status = USER_STATUS_BLOCKED), 1, activeAdmins = 1) }
        assertFailsWith<ServiceException> { updatedUser(other, UpdateUserRequest(2, isAdmin = false), 1, activeAdmins = 1) }
        assertEquals(USER_STATUS_BLOCKED, updatedUser(other, UpdateUserRequest(2, status = USER_STATUS_BLOCKED), 1, activeAdmins = 2).status)
        // An invited administrator isn't active: blocking them never leaves fewer active ones
        val invited = user(id = 2, isAdmin = true, status = USER_STATUS_INVITED)
        assertEquals(USER_STATUS_BLOCKED, updatedUser(invited, UpdateUserRequest(2, status = USER_STATUS_BLOCKED), 1, activeAdmins = 1).status)
    }

    @Test
    fun deletingNeitherOneselfNorTheLastAdministrator() {
        val admin = user(id = 1, isAdmin = true, status = USER_STATUS_ACTIVE)
        assertEquals("Not for yourself", deletionProblem(admin, adminId = 1, activeAdmins = 2))
        assertEquals("The last administrator", deletionProblem(admin, adminId = 3, activeAdmins = 1))
        assertNull(deletionProblem(admin, adminId = 3, activeAdmins = 2))
        assertNull(deletionProblem(user(id = 2), adminId = 1, activeAdmins = 1))
    }

    @Test
    fun theFirstAdministratorIsTheConfiguredAddress() {
        val invited = user(id = 2)
        assertEquals(USER_STATUS_INVITED, asFirstAdmin(invited).status)
        assertTrue(asFirstAdmin(invited).isAdmin)
        val blocked = user(id = 2, status = USER_STATUS_BLOCKED, activatedAt = "2026-11-29T11:00:00.000Z")
        // A blocked one is invited again: only who reads the mailbox gets in
        assertEquals(USER_STATUS_INVITED, asFirstAdmin(blocked).status)
        assertEquals(USER_STATUS_ACTIVE, asFirstAdmin(user(id = 2, status = USER_STATUS_ACTIVE)).status)
        assertEquals("mary.smith", firstAdminName("mary.smith@example.com"))
    }
}
