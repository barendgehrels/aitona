package org.barend.aitona.settings

import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.PageColumn
import org.barend.aitona.foundation.canSaveFiles
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.nav_settings
import org.barend.aitona.resources.settings_export_text
import org.barend.aitona.resources.settings_export_title
import org.barend.aitona.resources.settings_export_unavailable
import org.barend.aitona.resources.settings_reload_text
import org.barend.aitona.resources.tree_export_gedcom
import org.barend.aitona.resources.tree_reload
import org.barend.aitona.resources.tree_exporting
import org.barend.aitona.tree.TreeGateway
import org.jetbrains.compose.resources.stringResource

@Composable
fun SettingsScreen(
    gateway: TreeGateway,
    messages: MessageStore,
    modifier: Modifier = Modifier,
    /** One view model per key, such as per user */
    key: String? = null,
    viewModel: SettingsViewModel = viewModel(key = key) { SettingsViewModel(gateway::exportGedcom, messages) },
    /** Who is logged in, with changing the password and logging out */
    account: @Composable () -> Unit = {},
    /** Loads the tree and the documents anew */
    onReload: () -> Unit = {},
) {
    val uiState by viewModel.settingsUiState.collectAsState()
    SettingsContent(uiState, viewModel::onAction, modifier, account, onReload)
}

@Composable
fun SettingsContent(
    uiState: SettingsUiState,
    onAction: (SettingsAction) -> Unit,
    modifier: Modifier = Modifier,
    account: @Composable () -> Unit = {},
    onReload: () -> Unit = {},
) {
    PageColumn(modifier) {
        Text(stringResource(Res.string.nav_settings), style = MaterialTheme.typography.headlineSmall)
        account()
        HorizontalDivider()
        Text(stringResource(Res.string.tree_reload), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(Res.string.settings_reload_text), style = MaterialTheme.typography.bodyMedium)
        OutlinedButton(onClick = onReload) { Text(stringResource(Res.string.tree_reload)) }
        HorizontalDivider()
        Text(stringResource(Res.string.settings_export_title), style = MaterialTheme.typography.titleMedium)
        Text(stringResource(Res.string.settings_export_text), style = MaterialTheme.typography.bodyMedium)
        if (canSaveFiles) {
            OutlinedButton(onClick = { onAction(SettingsAction.ExportGedcom) }, enabled = !uiState.isExporting) {
                Text(stringResource(if (uiState.isExporting) Res.string.tree_exporting else Res.string.tree_export_gedcom))
            }
        } else {
            Text(
                stringResource(Res.string.settings_export_unavailable),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}
