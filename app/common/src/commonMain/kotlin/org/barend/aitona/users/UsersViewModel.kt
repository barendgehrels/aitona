package org.barend.aitona.users

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.barend.aitona.account.InviteRequest
import org.barend.aitona.account.USER_STATUS_ACTIVE
import org.barend.aitona.account.USER_STATUS_BLOCKED
import org.barend.aitona.account.USER_STATUS_INVITED
import org.barend.aitona.account.UpdateUserRequest
import org.barend.aitona.account.UserInfo
import org.barend.aitona.account.isEmailValid
import org.barend.aitona.account.isUserNameValid
import org.barend.aitona.account.normalizedEmail
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.problem_user_email_invalid
import org.barend.aitona.resources.problem_user_name_invalid
import org.barend.aitona.resources.users_deleted
import org.barend.aitona.resources.users_invite_sent
import org.jetbrains.compose.resources.StringResource

/** The languages of an invite: those of the apps, each by its own name */
val USER_LANGUAGES = listOf("en" to "English", "nl" to "Nederlands", "de" to "Deutsch", "fr" to "Français", "it" to "Italiano")

/** A user to invite ([id] null), or the changes of one */
data class UserDraft(
    val id: Int? = null,
    val email: String = "",
    val name: String = "",
    val language: String = USER_LANGUAGES.first().first,
    val mayEdit: Boolean = false,
    val mayUploadMedia: Boolean = false,
    val isAdmin: Boolean = false,
    /** Whether is_admin may change: not one's own, nor that of the last active administrator */
    val canChangeAdmin: Boolean = true,
) {
    val isInvite: Boolean get() = id == null

    fun problem(): StringResource? = when {
        isInvite && !isEmailValid(normalizedEmail(email)) -> Res.string.problem_user_email_invalid
        !isUserNameValid(name.trim()) -> Res.string.problem_user_name_invalid
        else -> null
    }
}

fun UserInfo.toDraft(canChangeAdmin: Boolean) = UserDraft(
    id, email, name, language.ifEmpty { USER_LANGUAGES.first().first }, mayEdit, mayUploadMedia, isAdmin, canChangeAdmin,
)

val UserInfo.isActiveAdmin: Boolean get() = isAdmin && status == USER_STATUS_ACTIVE

/**
 * Whether [user] may be blocked, deleted or lose is_admin, by [ownEmail]: not oneself, nor the
 * last active administrator (the service checks this too).
 */
fun mayLockOut(user: UserInfo, users: List<UserInfo>, ownEmail: String?): Boolean =
    user.email != ownEmail && !(user.isActiveAdmin && users.count { it.isActiveAdmin } <= 1)

data class UsersUiState(
    val users: List<UserInfo> = emptyList(),
    val isLoading: Boolean = false,
    val draft: UserDraft? = null,
    val draftProblem: StringResource? = null,
    val isSaving: Boolean = false,
    /** Asked to confirm */
    val toDelete: UserInfo? = null,
)

sealed interface UsersAction {
    data object Load : UsersAction
    data object Invite : UsersAction
    data class Edit(val user: UserInfo) : UsersAction
    data class ChangeDraft(val draft: UserDraft) : UsersAction
    data object Save : UsersAction
    data object Cancel : UsersAction
    data class Block(val user: UserInfo, val isBlocked: Boolean) : UsersAction
    data class Resend(val user: UserInfo) : UsersAction
    data class AskDelete(val user: UserInfo?) : UsersAction
    data object Delete : UsersAction
}

class UsersViewModel(
    private val gateway: UsersGateway,
    private val messages: MessageStore,
    /** Who is logged in: they cannot block, delete or demote themselves */
    private val ownEmail: String?,
) : ViewModel() {
    private val state = MutableStateFlow(UsersUiState())
    val usersUiState: StateFlow<UsersUiState> = state

    fun onAction(action: UsersAction) {
        when (action) {
            UsersAction.Load -> load()
            UsersAction.Invite -> state.update { it.copy(draft = UserDraft(), draftProblem = null) }
            is UsersAction.Edit -> state.update {
                it.copy(draft = action.user.toDraft(mayLockOut(action.user, it.users, ownEmail)), draftProblem = null)
            }
            is UsersAction.ChangeDraft -> state.update { it.copy(draft = action.draft, draftProblem = null) }
            UsersAction.Save -> save()
            UsersAction.Cancel -> state.update { it.copy(draft = null, draftProblem = null) }
            is UsersAction.Block -> update(UpdateUserRequest(action.user.id, status = if (action.isBlocked) USER_STATUS_BLOCKED else USER_STATUS_ACTIVE))
            is UsersAction.Resend -> resend(action.user)
            is UsersAction.AskDelete -> state.update { it.copy(toDelete = action.user) }
            UsersAction.Delete -> delete()
        }
    }

    private fun load() {
        if (state.value.isLoading) return
        state.update { it.copy(isLoading = true) }
        viewModelScope.launch {
            gateway.users().fold(
                onSuccess = { users -> state.update { it.copy(users = users) } },
                onFailure = { messages.show(it) },
            )
            state.update { it.copy(isLoading = false) }
        }
    }

    /** [user] in the list: replaced, or added at the end */
    private fun replaced(user: UserInfo) = state.update { current ->
        val users = if (current.users.any { it.id == user.id }) current.users.map { if (it.id == user.id) user else it } else current.users + user
        current.copy(users = users)
    }

    private fun save() {
        val draft = state.value.draft ?: return
        if (state.value.isSaving) return
        draft.problem()?.let { problem -> state.update { it.copy(draftProblem = problem) }; return }
        state.update { it.copy(isSaving = true) }
        viewModelScope.launch {
            val result = if (draft.id == null) {
                gateway.invite(InviteRequest(normalizedEmail(draft.email), draft.name.trim(), draft.mayEdit, draft.mayUploadMedia, draft.isAdmin, draft.language))
            } else {
                gateway.update(UpdateUserRequest(
                    draft.id, name = draft.name.trim(), mayEdit = draft.mayEdit, mayUploadMedia = draft.mayUploadMedia,
                    isAdmin = draft.isAdmin.takeIf { draft.canChangeAdmin }, language = draft.language,
                ))
            }
            result.fold(
                onSuccess = { user ->
                    replaced(user)
                    state.update { it.copy(draft = null) }
                    if (draft.isInvite) messages.show(Res.string.users_invite_sent, user.email)
                },
                onFailure = { messages.show(it) },
            )
            state.update { it.copy(isSaving = false) }
        }
    }

    private fun update(request: UpdateUserRequest) {
        viewModelScope.launch {
            gateway.update(request).fold(onSuccess = ::replaced, onFailure = { messages.show(it) })
        }
    }

    private fun resend(user: UserInfo) {
        if (user.status != USER_STATUS_INVITED) return
        viewModelScope.launch {
            gateway.resend(user.id).fold(
                onSuccess = { messages.show(Res.string.users_invite_sent, user.email) },
                onFailure = { messages.show(it) },
            )
        }
    }

    private fun delete() {
        val user = state.value.toDelete ?: return
        state.update { it.copy(toDelete = null) }
        viewModelScope.launch {
            gateway.delete(user.id).fold(
                onSuccess = {
                    state.update { current -> current.copy(users = current.users.filterNot { it.id == user.id }) }
                    messages.show(Res.string.users_deleted, user.name)
                },
                onFailure = { messages.show(it) },
            )
        }
    }
}
