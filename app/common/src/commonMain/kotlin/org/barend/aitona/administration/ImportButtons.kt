package org.barend.aitona.administration

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.barend.aitona.account.UploadTokenResponse
import org.barend.aitona.account.UPLOAD_TOKEN_VARIABLE
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.RefreshSignal
import org.barend.aitona.foundation.ServiceSettings
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.button_cancel
import org.barend.aitona.resources.button_close
import org.barend.aitona.resources.import_add
import org.barend.aitona.resources.import_add_text
import org.barend.aitona.resources.import_choose_file
import org.barend.aitona.resources.import_gedcom
import org.barend.aitona.resources.import_importing
import org.barend.aitona.resources.import_mark
import org.barend.aitona.resources.import_replace
import org.barend.aitona.resources.import_replace_warning
import org.barend.aitona.resources.upload_media
import org.barend.aitona.resources.upload_token_text
import org.barend.aitona.resources.upload_token_title
import org.jetbrains.compose.resources.stringResource

/** "Import GEDCOM" and "Upload media", beside "Export GEDCOM", for an administrator */
@Composable
fun ImportButtons(
    gateway: ImportGateway,
    messages: MessageStore,
    refresh: RefreshSignal?,
    /** One view model per user */
    key: String?,
    viewModel: ImportViewModel = viewModel(key = "import:$key") { ImportViewModel(gateway, messages, refresh) },
) {
    val uiState by viewModel.importUiState.collectAsState()
    val hasGedcom = ServiceSettings.config.collectAsState().value.hasGedcom
    ImportButtonsContent(uiState, viewModel::onAction, hasGedcom)
}

@Composable
fun ImportButtonsContent(uiState: ImportUiState, onAction: (ImportAction) -> Unit, hasGedcom: Boolean = true) {
    if (hasGedcom) {
        OutlinedButton(onClick = { onAction(ImportAction.Open) }, enabled = !uiState.isImporting) {
            Text(stringResource(if (uiState.isImporting) Res.string.import_importing else Res.string.import_gedcom))
        }
    }
    OutlinedButton(onClick = { onAction(ImportAction.GetUploadToken) }, enabled = !uiState.isGettingToken) {
        Text(stringResource(Res.string.upload_media))
    }
    uiState.draft?.takeIf { hasGedcom }?.let { ImportDialog(it, uiState, onAction) }
    uiState.uploadToken?.let { UploadTokenDialog(it, onAction) }
}

@Composable
private fun ImportDialog(draft: ImportDraft, uiState: ImportUiState, onAction: (ImportAction) -> Unit) {
    AlertDialog(
        onDismissRequest = { if (!uiState.isImporting) onAction(ImportAction.Cancel) },
        title = { Text(stringResource(Res.string.import_gedcom)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { onAction(ImportAction.PickFile) }, enabled = !uiState.isImporting) {
                    Text(draft.fileName ?: stringResource(Res.string.import_choose_file))
                }
                if (draft.canReplace) {
                    Choice(stringResource(Res.string.import_replace), selected = !draft.isAddition) { onAction(ImportAction.SetAddition(false)) }
                    Choice(stringResource(Res.string.import_add), selected = draft.isAddition) { onAction(ImportAction.SetAddition(true)) }
                } else {
                    Text(stringResource(Res.string.import_add), style = MaterialTheme.typography.bodyMedium)
                }
                if (draft.isAddition) {
                    Text(stringResource(Res.string.import_add_text), style = MaterialTheme.typography.bodySmall)
                } else {
                    Text(stringResource(Res.string.import_replace_warning), color = MaterialTheme.colorScheme.error)
                }
                OutlinedTextField(
                    draft.mark, { onAction(ImportAction.SetMark(it)) }, label = { Text(stringResource(Res.string.import_mark)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth(),
                )
                uiState.draftProblem?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {
            Button(onClick = { onAction(ImportAction.Import) }, enabled = !uiState.isImporting) {
                Text(stringResource(if (uiState.isImporting) Res.string.import_importing else Res.string.import_gedcom))
            }
        },
        dismissButton = {
            TextButton(onClick = { onAction(ImportAction.Cancel) }, enabled = !uiState.isImporting) { Text(stringResource(Res.string.button_cancel)) }
        },
    )
}

@Composable
private fun Choice(label: String, selected: Boolean, onSelect: () -> Unit) {
    Row(Modifier.fillMaxWidth().selectable(selected, onClick = onSelect), verticalAlignment = Alignment.CenterVertically) {
        RadioButton(selected, onClick = onSelect)
        Text(label, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun UploadTokenDialog(token: UploadTokenResponse, onAction: (ImportAction) -> Unit) {
    AlertDialog(
        onDismissRequest = { onAction(ImportAction.CloseUploadToken) },
        title = { Text(stringResource(Res.string.upload_token_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.upload_token_text, token.expiresAt.take(16).replace('T', ' ') + " UTC"))
                SelectionContainer {
                    Text("export $UPLOAD_TOKEN_VARIABLE=${token.token}", fontFamily = FontFamily.Monospace)
                }
            }
        },
        confirmButton = { TextButton(onClick = { onAction(ImportAction.CloseUploadToken) }) { Text(stringResource(Res.string.button_close)) } },
    )
}
