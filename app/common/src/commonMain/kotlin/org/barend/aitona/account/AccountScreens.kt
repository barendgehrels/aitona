package org.barend.aitona.account

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.input.TextFieldState
import androidx.compose.foundation.text.input.TextObfuscationMode
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedSecureTextField
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLocale
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.intl.Locale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import org.barend.aitona.foundation.Session
import org.barend.aitona.foundation.UiText
import org.barend.aitona.foundation.text
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.button_cancel
import org.barend.aitona.resources.button_change
import org.barend.aitona.resources.button_forgot_password
import org.barend.aitona.resources.button_invite_administrator
import org.barend.aitona.resources.button_log_in
import org.barend.aitona.resources.label_current_password
import org.barend.aitona.resources.label_email
import org.barend.aitona.resources.label_new_password
import org.barend.aitona.resources.label_password
import org.barend.aitona.resources.login_intro
import org.barend.aitona.resources.login_no_account
import org.barend.aitona.resources.login_no_administrator
import org.barend.aitona.resources.menu_change_password
import org.barend.aitona.resources.menu_log_out
import org.barend.aitona.resources.settings_account
import org.jetbrains.compose.resources.stringResource

@Composable
fun LoginContent(
    appTitle: String,
    uiState: AccountUiState,
    email: TextFieldState,
    password: TextFieldState,
    onAction: (AccountAction) -> Unit,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(Unit) { onAction(AccountAction.CheckAdministrator) }
    Box(modifier.fillMaxSize().verticalScroll(rememberScrollState()), contentAlignment = Alignment.TopCenter) {
        Column(
            modifier = Modifier.widthIn(max = 420.dp).fillMaxWidth().padding(24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(appTitle, style = MaterialTheme.typography.headlineSmall)
            Text(stringResource(Res.string.login_intro), style = MaterialTheme.typography.bodyMedium)
            Field(
                state = email,
                label = stringResource(Res.string.label_email),
                error = uiState.emailError,
                keyboardType = KeyboardType.Email,
            )
            Field(
                state = password,
                label = stringResource(Res.string.label_password),
                error = uiState.passwordError,
                keyboardType = KeyboardType.Password,
                onDone = { onAction(AccountAction.LogIn) },
            )
            Button(onClick = { onAction(AccountAction.LogIn) }, enabled = !uiState.isBusy) {
                Text(stringResource(Res.string.button_log_in))
            }
            TextButton(onClick = { onAction(AccountAction.ResetPassword) }, enabled = !uiState.isBusy) {
                Text(stringResource(Res.string.button_forgot_password))
            }
            Text(
                stringResource(Res.string.login_no_account),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (uiState.canInviteAdministrator) {
                val language = LocalLocale.current.language
                Text(stringResource(Res.string.login_no_administrator), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { onAction(AccountAction.InviteAdministrator(language)) }, enabled = !uiState.isBusy) {
                    Text(stringResource(Res.string.button_invite_administrator))
                }
            }
        }
    }
}

/** In the settings: who is logged in, and changing the password or logging out. */
@Composable
fun AccountSection(
    session: Session,
    uiState: AccountUiState,
    currentPassword: TextFieldState,
    newPassword: TextFieldState,
    onAction: (AccountAction) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(Res.string.settings_account), style = MaterialTheme.typography.titleMedium)
        session.name?.let { Text(it, style = MaterialTheme.typography.bodyLarge) }
        session.email?.let {
            Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.padding(top = 4.dp)) {
            OutlinedButton(onClick = { onAction(AccountAction.ShowChangePassword(true)) }) {
                Text(stringResource(Res.string.menu_change_password))
            }
            OutlinedButton(onClick = { onAction(AccountAction.LogOut) }) { Text(stringResource(Res.string.menu_log_out)) }
        }
    }
    if (uiState.isChangingPassword) ChangePasswordDialog(uiState, currentPassword, newPassword, onAction)
}

@Composable
private fun ChangePasswordDialog(
    uiState: AccountUiState,
    currentPassword: TextFieldState,
    newPassword: TextFieldState,
    onAction: (AccountAction) -> Unit,
) {
    AlertDialog(
        onDismissRequest = { onAction(AccountAction.ShowChangePassword(false)) },
        title = { Text(stringResource(Res.string.menu_change_password)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Field(
                    state = currentPassword,
                    label = stringResource(Res.string.label_current_password),
                    error = uiState.currentPasswordError,
                    keyboardType = KeyboardType.Password,
                )
                Field(
                    state = newPassword,
                    label = stringResource(Res.string.label_new_password),
                    error = uiState.newPasswordError,
                    hint = PASSWORD_RULES_HINT,
                    keyboardType = KeyboardType.Password,
                    onDone = { onAction(AccountAction.ChangePassword) },
                )
            }
        },
        confirmButton = {
            Button(onClick = { onAction(AccountAction.ChangePassword) }, enabled = !uiState.isBusy) { Text(stringResource(Res.string.button_change)) }
        },
        dismissButton = {
            TextButton(onClick = { onAction(AccountAction.ShowChangePassword(false)) }) { Text(stringResource(Res.string.button_cancel)) }
        },
    )
}

/** A text field; a password field for KeyboardType.Password. [onDone]: the keyboard's Done (Enter). */
@Composable
private fun Field(
    state: TextFieldState,
    label: String,
    error: UiText?,
    keyboardType: KeyboardType,
    hint: UiText? = null,
    onDone: (() -> Unit)? = null,
) {
    val supportingText: (@Composable () -> Unit)? = (error ?: hint)?.let { text -> { Text(text.text()) } }
    val keyboardOptions = KeyboardOptions(
        keyboardType = keyboardType,
        imeAction = if (onDone != null) ImeAction.Done else ImeAction.Next,
    )
    val onKeyboardAction: ((() -> Unit) -> Unit)? = onDone?.let { action -> { _ -> action() } }

    if (keyboardType == KeyboardType.Password) {
        OutlinedSecureTextField(
            state = state,
            label = { Text(label) },
            isError = error != null,
            supportingText = supportingText,
            textObfuscationMode = TextObfuscationMode.Hidden,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            modifier = Modifier.fillMaxWidth(),
        )
    } else {
        OutlinedTextField(
            state = state,
            label = { Text(label) },
            isError = error != null,
            supportingText = supportingText,
            keyboardOptions = keyboardOptions,
            onKeyboardAction = onKeyboardAction,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
