package org.barend.aitona.users

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.barend.aitona.account.InviteRequest
import org.barend.aitona.account.USER_STATUS_ACTIVE
import org.barend.aitona.account.USER_STATUS_BLOCKED
import org.barend.aitona.account.USER_STATUS_INVITED
import org.barend.aitona.account.UpdateUserRequest
import org.barend.aitona.account.UserInfo
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.problem_user_email_invalid
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private fun info(id: Int, email: String, isAdmin: Boolean = false, status: String = USER_STATUS_ACTIVE) =
    UserInfo(id, email, "User $id", mayEdit = isAdmin, mayUploadMedia = isAdmin, isAdmin = isAdmin, status = status, createdAt = "2026-12-01")

private class FakeUsersGateway(var users: List<UserInfo>) : UsersGateway {
    val invites = mutableListOf<InviteRequest>()
    val updates = mutableListOf<UpdateUserRequest>()
    val deleted = mutableListOf<Int>()
    val resent = mutableListOf<Int>()

    override suspend fun users() = Result.success(users)

    override suspend fun invite(request: InviteRequest): Result<UserInfo> {
        invites += request
        return Result.success(UserInfo(9, request.email, request.name, request.mayEdit, request.mayUploadMedia, request.isAdmin,
            USER_STATUS_INVITED, "2026-12-12", language = request.language))
    }

    override suspend fun update(request: UpdateUserRequest): Result<UserInfo> {
        updates += request
        val user = users.first { it.id == request.id }
        return Result.success(user.copy(name = request.name ?: user.name, status = request.status ?: user.status))
    }

    override suspend fun resend(id: Int): Result<Unit> = Result.success(Unit).also { resent += id }

    override suspend fun delete(id: Int): Result<Unit> = Result.success(Unit).also { deleted += id }
}

@OptIn(ExperimentalCoroutinesApi::class)
class UsersViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val me = info(1, "me@example.com", isAdmin = true)
    private val mary = info(2, "mary@example.com")
    private val peter = info(3, "peter@example.com", status = USER_STATUS_INVITED)

    @Test
    fun neitherOneselfNorTheLastAdministratorIsLockedOut() {
        val users = listOf(me, mary)
        assertFalse(mayLockOut(me, users, "me@example.com"))
        assertTrue(mayLockOut(mary, users, "me@example.com"))
        // The only active administrator, seen by another administrator who is blocked
        assertFalse(mayLockOut(me, users, "other@example.com"))
        val second = info(4, "ken@example.com", isAdmin = true)
        assertTrue(mayLockOut(me, users + second, "ken@example.com"))
    }

    @Test
    fun inviteChecksTheDraftAndAddsTheUser() = runTest(dispatcher) {
        val gateway = FakeUsersGateway(listOf(me, mary))
        val viewModel = UsersViewModel(gateway, MessageStore(), "me@example.com")
        viewModel.onAction(UsersAction.Load)
        advanceUntilIdle()
        viewModel.onAction(UsersAction.Invite)
        viewModel.onAction(UsersAction.ChangeDraft(UserDraft(email = "no address", name = "John")))
        viewModel.onAction(UsersAction.Save)
        assertEquals(Res.string.problem_user_email_invalid, viewModel.usersUiState.value.draftProblem)
        viewModel.onAction(UsersAction.ChangeDraft(UserDraft(email = " John@Example.com ", name = " John Johnson ", language = "nl", mayEdit = true)))
        viewModel.onAction(UsersAction.Save)
        advanceUntilIdle()
        assertEquals(InviteRequest("john@example.com", "John Johnson", mayEdit = true, language = "nl"), gateway.invites.single())
        val state = viewModel.usersUiState.value
        assertNull(state.draft)
        assertEquals(listOf(1, 2, 9), state.users.map { it.id })
    }

    @Test
    fun editingOneselfKeepsIsAdmin() = runTest(dispatcher) {
        val gateway = FakeUsersGateway(listOf(me, mary))
        val viewModel = UsersViewModel(gateway, MessageStore(), "me@example.com")
        viewModel.onAction(UsersAction.Load)
        advanceUntilIdle()
        viewModel.onAction(UsersAction.Edit(me))
        val draft = viewModel.usersUiState.value.draft!!
        assertFalse(draft.canChangeAdmin)
        viewModel.onAction(UsersAction.ChangeDraft(draft.copy(name = "Me")))
        viewModel.onAction(UsersAction.Save)
        advanceUntilIdle()
        val request = gateway.updates.single()
        assertEquals("Me", request.name)
        assertNull(request.isAdmin)
        assertEquals("en", request.language)
        assertEquals("Me", viewModel.usersUiState.value.users.first().name)
    }

    @Test
    fun blockResendAndDelete() = runTest(dispatcher) {
        val gateway = FakeUsersGateway(listOf(me, mary, peter))
        val viewModel = UsersViewModel(gateway, MessageStore(), "me@example.com")
        viewModel.onAction(UsersAction.Load)
        advanceUntilIdle()
        viewModel.onAction(UsersAction.Block(mary, isBlocked = true))
        advanceUntilIdle()
        assertEquals(USER_STATUS_BLOCKED, viewModel.usersUiState.value.users[1].status)
        viewModel.onAction(UsersAction.Resend(mary))   // not invited: nothing
        viewModel.onAction(UsersAction.Resend(peter))
        advanceUntilIdle()
        assertEquals(listOf(3), gateway.resent)
        viewModel.onAction(UsersAction.AskDelete(peter))
        assertEquals(peter, viewModel.usersUiState.value.toDelete)
        viewModel.onAction(UsersAction.Delete)
        advanceUntilIdle()
        assertEquals(listOf(3), gateway.deleted)
        assertEquals(listOf(1, 2), viewModel.usersUiState.value.users.map { it.id })
        assertNull(viewModel.usersUiState.value.toDelete)
    }
}
