package org.barend.aitona.account

import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.runtime.snapshotFlow
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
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

/** The texts of the fields are in the [AccountViewModel] as [TextFieldState]s, not here. */
data class AccountUiState(
    val emailError: UiText? = null,
    val passwordError: UiText? = null,
    /** The change-password dialog: shown and its error */
    val isChangingPassword: Boolean = false,
    val currentPasswordError: UiText? = null,
    val newPasswordError: UiText? = null,
    val isBusy: Boolean = false,
    /** No active administrator: the login screen offers to send the invite to the configured one */
    val canInviteAdministrator: Boolean = false,
)

sealed interface AccountAction {
    data object LogIn : AccountAction
    data object ResetPassword : AccountAction
    data class ShowChangePassword(val show: Boolean) : AccountAction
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

    /** The text fields, shown by the screens; the ViewModel reads what is in them */
    val email = TextFieldState()
    val password = TextFieldState()
    val currentPassword = TextFieldState()
    val newPassword = TextFieldState()

    init {
        clearErrorOnEdit(email) { it.copy(emailError = null) }
        clearErrorOnEdit(password) { it.copy(passwordError = null) }
        clearErrorOnEdit(currentPassword) { it.copy(currentPasswordError = null) }
        clearErrorOnEdit(newPassword) { it.copy(newPasswordError = null) }
    }

    fun onAction(action: AccountAction) = when (action) {
        AccountAction.LogIn -> logIn()
        AccountAction.ResetPassword -> resetPassword()
        is AccountAction.ShowChangePassword -> {
            currentPassword.clear()
            newPassword.clear()
            accountUiState.update {
                it.copy(isChangingPassword = action.show, currentPasswordError = null, newPasswordError = null)
            }
        }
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
        val enteredEmail = email.plainEmail()
        val enteredPassword = password.text.toString()
        val emailError = if (isEmailValid(enteredEmail)) null else uiText(Res.string.error_enter_email)
        val passwordError = if (enteredPassword.isNotEmpty()) null else uiText(Res.string.error_enter_password)
        if (emailError != null || passwordError != null) {
            accountUiState.update { it.copy(emailError = emailError, passwordError = passwordError) }
            return
        }
        busy {
            gateway.logIn(enteredEmail, enteredPassword).fold(
                onSuccess = {
                    session.setSession(it)
                    password.clear()
                },
                onFailure = { showError(it) },
            )
        }
    }

    private fun resetPassword() {
        val enteredEmail = email.plainEmail()
        if (!isEmailValid(enteredEmail)) {
            accountUiState.update { it.copy(emailError = uiText(Res.string.error_enter_email_first)) }
            return
        }
        busy {
            gateway.resetPassword(enteredEmail).fold(
                // The service answers the same for every address: so does the app
                onSuccess = { messages.show(Res.string.message_reset_sent, enteredEmail) },
                onFailure = { showError(it) },
            )
        }
    }

    private fun changePassword() {
        val currentPassword = currentPassword.text.toString()
        val newPassword = newPassword.text.toString()
        val currentError = if (currentPassword.isNotEmpty()) null else uiText(Res.string.error_enter_current_password)
        // The length here; the other rules (common, personal) only the service knows completely
        val newError = passwordProblem(newPassword)?.let { passwordProblemText(it) }
            ?: if (newPassword == currentPassword) uiText(Res.string.error_same_password) else null
        if (currentError != null || newError != null) {
            accountUiState.update { it.copy(currentPasswordError = currentError, newPasswordError = newError) }
            return
        }
        busy {
            gateway.changePassword(currentPassword, newPassword).fold(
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
        password.clear()
        currentPassword.clear()
        newPassword.clear()
        // The email stays, as it was: the next login starts with it
        accountUiState.value = AccountUiState()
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

    /** Typing in the field clears its error; the first (initial) value does not count as typing */
    private fun clearErrorOnEdit(field: TextFieldState, clear: (AccountUiState) -> AccountUiState) {
        viewModelScope.launch {
            snapshotFlow { field.text.toString() }.drop(1).collect { accountUiState.update(clear) }
        }
    }

    private fun TextFieldState.clear() = edit { replace(0, length, "") }

    /** The email as typed, without the spaces around it */
    private fun TextFieldState.plainEmail(): String = text.toString().trim()
}
