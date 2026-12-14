package org.barend.aitona.users

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.barend.aitona.account.USER_STATUS_BLOCKED
import org.barend.aitona.account.USER_STATUS_INVITED
import org.barend.aitona.account.UserInfo
import org.barend.aitona.foundation.LanguageFlag
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.button_cancel
import org.barend.aitona.resources.button_delete
import org.barend.aitona.resources.button_edit
import org.barend.aitona.resources.button_save
import org.barend.aitona.resources.label_email
import org.barend.aitona.resources.label_language
import org.barend.aitona.resources.label_user_name
import org.barend.aitona.resources.users_block
import org.barend.aitona.resources.users_delete_text
import org.barend.aitona.resources.users_delete_title
import org.barend.aitona.resources.users_edit_title
import org.barend.aitona.resources.users_invite
import org.barend.aitona.resources.users_invite_title
import org.barend.aitona.resources.users_is_admin
import org.barend.aitona.resources.users_may_edit
import org.barend.aitona.resources.users_may_upload_media
import org.barend.aitona.resources.users_resend
import org.barend.aitona.resources.users_self
import org.barend.aitona.resources.users_status_active
import org.barend.aitona.resources.users_status_blocked
import org.barend.aitona.resources.users_status_invited
import org.barend.aitona.resources.users_text
import org.barend.aitona.resources.users_unblock
import org.jetbrains.compose.resources.stringResource

/** In the Studio's settings, a tab for an administrator: the users, inviting, changing and removing them */
@Composable
fun UsersSection(
    gateway: UsersGateway,
    messages: MessageStore,
    ownEmail: String?,
    modifier: Modifier = Modifier,
    viewModel: UsersViewModel = viewModel(key = "users:$ownEmail") { UsersViewModel(gateway, messages, ownEmail) },
) {
    val uiState by viewModel.usersUiState.collectAsState()
    LaunchedEffect(Unit) { viewModel.onAction(UsersAction.Load) }
    UsersContent(uiState, ownEmail, viewModel::onAction, modifier)
}

/** A lazy list, so that many users scroll well; as wide as the other settings */
@Composable
fun UsersContent(uiState: UsersUiState, ownEmail: String?, onAction: (UsersAction) -> Unit, modifier: Modifier = Modifier) {
    val item = Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(horizontal = 24.dp)
    LazyColumn(
        modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(8.dp),
        contentPadding = PaddingValues(vertical = 24.dp),
    ) {
        item(key = "header") {
            Column(item, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.users_text), style = MaterialTheme.typography.bodyMedium)
                OutlinedButton(onClick = { onAction(UsersAction.Invite) }) { Text(stringResource(Res.string.users_invite)) }
            }
        }
        items(uiState.users, key = { it.id }) { user -> UserRow(user, uiState.users, ownEmail, onAction, item) }
    }
    uiState.draft?.let { UserDialog(it, uiState, onAction) }
    uiState.toDelete?.let { DeleteUserDialog(it, onAction) }
}

@Composable
private fun statusText(user: UserInfo): String = stringResource(
    when (user.status) {
        USER_STATUS_INVITED -> Res.string.users_status_invited
        USER_STATUS_BLOCKED -> Res.string.users_status_blocked
        else -> Res.string.users_status_active
    },
)

/** The status and what the user may do, such as "active · edit, upload media" */
@Composable
private fun rightsText(user: UserInfo): String {
    val rights = buildList {
        if (user.isAdmin) add(stringResource(Res.string.users_is_admin))
        else {
            if (user.mayEdit) add(stringResource(Res.string.users_may_edit))
            if (user.mayUploadMedia) add(stringResource(Res.string.users_may_upload_media))
        }
    }
    return (listOf(statusText(user)) + rights).joinToString(" · ")
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun UserRow(user: UserInfo, users: List<UserInfo>, ownEmail: String?, onAction: (UsersAction) -> Unit, modifier: Modifier) {
    val mayLockOut = mayLockOut(user, users, ownEmail)
    Column(modifier) {
        val self = if (user.email == ownEmail) " " + stringResource(Res.string.users_self) else ""
        Text(user.name + self, style = MaterialTheme.typography.bodyLarge)
        Text(user.email, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(rightsText(user), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (user.language.isNotEmpty()) LanguageFlag(user.language)
        }
        FlowRow(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            TextButton(onClick = { onAction(UsersAction.Edit(user)) }) { Text(stringResource(Res.string.button_edit)) }
            if (user.status == USER_STATUS_INVITED) {
                TextButton(onClick = { onAction(UsersAction.Resend(user)) }) { Text(stringResource(Res.string.users_resend)) }
            }
            if (user.status == USER_STATUS_BLOCKED) {
                TextButton(onClick = { onAction(UsersAction.Block(user, isBlocked = false)) }) { Text(stringResource(Res.string.users_unblock)) }
            } else if (mayLockOut) {
                TextButton(onClick = { onAction(UsersAction.Block(user, isBlocked = true)) }) { Text(stringResource(Res.string.users_block)) }
            }
            if (mayLockOut) {
                TextButton(onClick = { onAction(UsersAction.AskDelete(user)) }) { Text(stringResource(Res.string.button_delete)) }
            }
        }
    }
}

@Composable
private fun UserDialog(draft: UserDraft, uiState: UsersUiState, onAction: (UsersAction) -> Unit) {
    fun change(changed: UserDraft) = onAction(UsersAction.ChangeDraft(changed))
    AlertDialog(
        onDismissRequest = { onAction(UsersAction.Cancel) },
        title = { Text(if (draft.isInvite) stringResource(Res.string.users_invite_title) else stringResource(Res.string.users_edit_title, draft.name)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedTextField(
                    draft.email, { change(draft.copy(email = it)) }, label = { Text(stringResource(Res.string.label_email)) },
                    singleLine = true, enabled = draft.isInvite, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                )
                OutlinedTextField(
                    draft.name, { change(draft.copy(name = it)) }, label = { Text(stringResource(Res.string.label_user_name)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                LanguageField(draft.language) { change(draft.copy(language = it)) }
                CheckRow(stringResource(Res.string.users_may_edit), draft.mayEdit || draft.isAdmin, enabled = !draft.isAdmin) {
                    change(draft.copy(mayEdit = it))
                }
                CheckRow(stringResource(Res.string.users_may_upload_media), draft.mayUploadMedia || draft.isAdmin, enabled = !draft.isAdmin) {
                    change(draft.copy(mayUploadMedia = it))
                }
                CheckRow(stringResource(Res.string.users_is_admin), draft.isAdmin, enabled = draft.canChangeAdmin) {
                    change(draft.copy(isAdmin = it))
                }
                uiState.draftProblem?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(onClick = { onAction(UsersAction.Save) }, enabled = !uiState.isSaving) {
                Text(stringResource(if (draft.isInvite) Res.string.users_invite else Res.string.button_save))
            }
        },
        dismissButton = { TextButton(onClick = { onAction(UsersAction.Cancel) }) { Text(stringResource(Res.string.button_cancel)) } },
    )
}

@Composable
private fun CheckRow(label: String, checked: Boolean, enabled: Boolean, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked, onChange, enabled = enabled)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun LanguageField(language: String, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box {
        OutlinedTextField(
            USER_LANGUAGES.firstOrNull { it.first == language }?.second ?: language, {}, readOnly = true, singleLine = true,
            label = { Text(stringResource(Res.string.label_language)) }, modifier = Modifier.fillMaxWidth(),
            leadingIcon = { LanguageFlag(language) },
            trailingIcon = { IconButton(onClick = { open = true }) { Text("▾") } },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for ((code, name) in USER_LANGUAGES) {
                DropdownMenuItem(text = { Text(name) }, leadingIcon = { LanguageFlag(code) }, onClick = {
                    open = false
                    onChange(code)
                })
            }
        }
    }
}

@Composable
private fun DeleteUserDialog(user: UserInfo, onAction: (UsersAction) -> Unit) {
    AlertDialog(
        onDismissRequest = { onAction(UsersAction.AskDelete(null)) },
        title = { Text(stringResource(Res.string.users_delete_title, user.name)) },
        text = { Text(stringResource(Res.string.users_delete_text, user.name, user.email)) },
        confirmButton = { Button(onClick = { onAction(UsersAction.Delete) }) { Text(stringResource(Res.string.button_delete)) } },
        dismissButton = { TextButton(onClick = { onAction(UsersAction.AskDelete(null)) }) { Text(stringResource(Res.string.button_cancel)) } },
    )
}
