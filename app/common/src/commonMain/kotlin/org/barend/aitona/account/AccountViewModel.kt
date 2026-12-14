package org.barend.aitona.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.barend.aitona.foundation.ApiException
import org.barend.aitona.foundation.ERROR_CODE_CHANGE_PASSWORD
import org.barend.aitona.foundation.ERROR_CODE_PASSWORD_RULES
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.SessionStore
import org.barend.aitona.foundation.UiText
import org.barend.aitona.foundation.uiText
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.error_enter_current_password
import org.barend.aitona.resources.error_enter_email
import org.barend.aitona.resources.error_enter_email_first
import org.barend.aitona.resources.error_enter_password
import org.barend.aitona.resources.error_same_password
import org.barend.aitona.resources.message_administrator_invited
import org.barend.aitona.resources.message_password_changed
import org.barend.aitona.resources.message_reset_sent

data class AccountUiState(
    val email: String = "",
    val password: String = "",
    val emailError: UiText? = null,
    val passwordError: UiText? = null,
    /** The change-password dialog: shown, its fields and its error */
    val isChangingPassword: Boolean = false,
    val currentPassword: String = "",
    val newPassword: String = "",
    val currentPasswordError: UiText? = null,
    val newPasswordError: UiText? = null,
    val isBusy: Boolean = false,
    /** No active administrator: the login screen offers to send the invite to the configured one */
    val canInviteAdministrator: Boolean = false,
)

sealed interface AccountAction {
    data class EditEmail(val text: String) : AccountAction
    data class EditPassword(val text: String) : AccountAction
    data object LogIn : AccountAction
    data object ResetPassword : AccountAction
    data class ShowChangePassword(val show: Boolean) : AccountAction
    data class EditCurrentPassword(val text: String) : AccountAction
    data class EditNewPassword(val text: String) : AccountAction
    data object ChangePassword : AccountAction
    data object LogOut : AccountAction
    /** Asks the service whether there is an administrator */
    data object CheckAdministrator : AccountAction
    /** [language]: of the app, for the email */
    data class InviteAdministrator(val language: String) : AccountAction
}

/** The login screen and the account menu, of both apps. */
class AccountViewModel(
    private val gateway: AccountGateway,
    private val session: SessionStore,
    private val messages: MessageStore,
) : ViewModel() {
    val accountUiState: StateFlow<AccountUiState>
        field = MutableStateFlow(AccountUiState())

    fun onAction(action: AccountAction) = when (action) {
        is AccountAction.EditEmail -> accountUiState.update { it.copy(email = action.text.trim(), emailError = null) }
        is AccountAction.EditPassword -> accountUiState.update { it.copy(password = action.text, passwordError = null) }
        AccountAction.LogIn -> logIn()
        AccountAction.ResetPassword -> resetPassword()
        is AccountAction.ShowChangePassword -> accountUiState.update {
            it.copy(
                isChangingPassword = action.show, currentPassword = "", newPassword = "",
                currentPasswordError = null, newPasswordError = null,
            )
        }
        is AccountAction.EditCurrentPassword ->
            accountUiState.update { it.copy(currentPassword = action.text, currentPasswordError = null) }
        is AccountAction.EditNewPassword ->
            accountUiState.update { it.copy(newPassword = action.text, newPasswordError = null) }
        AccountAction.ChangePassword -> changePassword()
        AccountAction.LogOut -> logOut()
        AccountAction.CheckAdministrator -> checkAdministrator()
        is AccountAction.InviteAdministrator -> inviteAdministrator(action.language)
    }

    private fun checkAdministrator() {
        viewModelScope.launch {
            // Failing quietly: the login works without it, and the service may be an old one
            val isNeeded = gateway.isFirstAdminNeeded().getOrDefault(false)
            accountUiState.update { it.copy(canInviteAdministrator = isNeeded) }
        }
    }

    private fun inviteAdministrator(language: String) {
        busy {
            gateway.inviteFirstAdmin(language).fold(
                onSuccess = { messages.show(Res.string.message_administrator_invited) },
                onFailure = { showError(it) },
            )
        }
    }

    private fun logIn() {
        val state = accountUiState.value
        val emailError = if (isEmailValid(state.email)) null else uiText(Res.string.error_enter_email)
        val passwordError = if (state.password.isNotEmpty()) null else uiText(Res.string.error_enter_password)
        if (emailError != null || passwordError != null) {
            accountUiState.update { it.copy(emailError = emailError, passwordError = passwordError) }
            return
        }
        busy {
            gateway.logIn(state.email, state.password).fold(
                onSuccess = {
                    session.setSession(it)
                    accountUiState.update { s -> s.copy(password = "") }
                },
                onFailure = { showError(it) },
            )
        }
    }

    private fun resetPassword() {
        val email = accountUiState.value.email
        if (!isEmailValid(email)) {
            accountUiState.update { it.copy(emailError = uiText(Res.string.error_enter_email_first)) }
            return
        }
        busy {
            gateway.resetPassword(email).fold(
                // The service answers the same for every address: so does the app
                onSuccess = { messages.show(Res.string.message_reset_sent, email) },
                onFailure = { showError(it) },
            )
        }
    }

    private fun changePassword() {
        val state = accountUiState.value
        val currentError = if (state.currentPassword.isNotEmpty()) null else uiText(Res.string.error_enter_current_password)
        // The length here; the other rules (common, personal) only the service knows completely
        val newError = passwordProblem(state.newPassword)?.let { passwordProblemText(it) }
            ?: if (state.newPassword == state.currentPassword) uiText(Res.string.error_same_password) else null
        if (currentError != null || newError != null) {
            accountUiState.update { it.copy(currentPasswordError = currentError, newPasswordError = newError) }
            return
        }
        busy {
            gateway.changePassword(state.currentPassword, state.newPassword).fold(
                onSuccess = {
                    session.setSession(it)
                    onAction(AccountAction.ShowChangePassword(false))
                    messages.show(Res.string.message_password_changed)
                },
                onFailure = { error ->
                    val text = accountErrorText(error)
                    when ((error as? ApiException)?.code) {
                        ERROR_CODE_CHANGE_PASSWORD ->
                            accountUiState.update { it.copy(currentPasswordError = text) }
                        ERROR_CODE_PASSWORD_RULES ->
                            accountUiState.update { it.copy(newPasswordError = text) }
                        else -> showError(error)
                    }
                },
            )
        }
    }

    private fun logOut() {
        session.logOut()
        accountUiState.value = AccountUiState(email = accountUiState.value.email)
    }

    private fun showError(error: Throwable) {
        val text = accountErrorText(error)
        if (text != null) messages.show(text, isError = true) else messages.show(error)
    }

    /** One call at a time: the buttons are disabled meanwhile. */
    private fun busy(block: suspend () -> Unit) {
        if (accountUiState.value.isBusy) return
        accountUiState.update { it.copy(isBusy = true) }
        viewModelScope.launch {
            try {
                block()
            } finally {
                accountUiState.update { it.copy(isBusy = false) }
            }
        }
    }
}
