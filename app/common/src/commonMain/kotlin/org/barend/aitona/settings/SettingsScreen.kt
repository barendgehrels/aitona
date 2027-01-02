package org.barend.aitona.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SecondaryTabRow
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.ServiceSettings
import org.barend.aitona.foundation.PageColumn
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.nav_settings
import org.barend.aitona.resources.nav_tree
import org.barend.aitona.resources.settings_account
import org.barend.aitona.resources.settings_export_title
import org.barend.aitona.resources.settings_reload_text
import org.barend.aitona.resources.tree_export_gedcom
import org.barend.aitona.resources.tree_reload
import org.barend.aitona.resources.users_title
import org.barend.aitona.tree.RelationLink
import org.barend.aitona.tree.TreeGateway
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

@Composable
fun SettingsScreen(
    gateway: TreeGateway,
    messages: MessageStore,
    modifier: Modifier = Modifier,
    /** One view model per key, such as per user */
    key: String? = null,
    viewModel: SettingsViewModel = viewModel(key = key) { SettingsViewModel(gateway::exportGedcom, messages) },
    /** Who is logged in, with changing the password and logging out: a tab of its own */
    account: (@Composable () -> Unit)? = null,
    /** The users, for the app's administrator (the Studio): a tab of its own, which lays itself out and scrolls */
    users: (@Composable (Modifier) -> Unit)? = null,
    /** Buttons beside "Export GEDCOM": importing, for the administrator (the Studio) */
    gedcomActions: @Composable () -> Unit = {},
    /** Loads the tree and the documents anew */
    onReload: () -> Unit = {},
    /** The person selected in the tree (with the name), for an export of a branch around them */
    selectedPerson: RelationLink? = null,
) {
    val uiState by viewModel.settingsUiState.collectAsState()
    SettingsContent(uiState, viewModel::onAction, modifier, account, users, gedcomActions, onReload, selectedPerson)
}

private enum class SettingsTab { Account, Tree, Users }

/** The settings in tabs: the account, the tree (reloading, exporting, importing) and the users; tabs without content are left out */
@Composable
fun SettingsContent(
    uiState: SettingsUiState,
    onAction: (SettingsAction) -> Unit,
    modifier: Modifier = Modifier,
    account: (@Composable () -> Unit)? = null,
    users: (@Composable (Modifier) -> Unit)? = null,
    gedcomActions: @Composable () -> Unit = {},
    onReload: () -> Unit = {},
    selectedPerson: RelationLink? = null,
) {
    val tabs = listOfNotNull(
        SettingsTab.Account.takeIf { account != null },
        SettingsTab.Tree,
        SettingsTab.Users.takeIf { users != null },
    )
    var selected by rememberSaveable { mutableStateOf(tabs.first().name) }
    val tab = tabs.firstOrNull { it.name == selected } ?: tabs.first()
    Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
        Column(Modifier.widthIn(max = 640.dp).fillMaxWidth().padding(start = 24.dp, end = 24.dp, top = 24.dp)) {
            Text(stringResource(Res.string.nav_settings), style = MaterialTheme.typography.headlineSmall)
            if (tabs.size > 1) {
                SecondaryTabRow(selectedTabIndex = tabs.indexOf(tab), Modifier.padding(top = 8.dp)) {
                    for (each in tabs) {
                        Tab(selected = each == tab, onClick = { selected = each.name }, text = { Text(stringResource(tabTitle(each))) })
                    }
                }
            }
        }
        val content = Modifier.fillMaxWidth().weight(1f)
        when (tab) {
            SettingsTab.Account -> PageColumn(content) { account?.invoke() }
            SettingsTab.Tree -> PageColumn(content) { TreeSettings(uiState, onAction, gedcomActions, onReload, selectedPerson) }
            SettingsTab.Users -> users?.invoke(content)
        }
    }
}

private fun tabTitle(tab: SettingsTab): StringResource = when (tab) {
    SettingsTab.Account -> Res.string.settings_account
    SettingsTab.Tree -> Res.string.nav_tree
    SettingsTab.Users -> Res.string.users_title
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun TreeSettings(
    uiState: SettingsUiState,
    onAction: (SettingsAction) -> Unit,
    gedcomActions: @Composable () -> Unit,
    onReload: () -> Unit,
    /** The person selected in the tree: the branches of an export are around them */
    selectedPerson: RelationLink?,
) {
    // Without GEDCOM (HAS_GEDCOM): no export and no import; the media upload of gedcomActions stays
    val hasGedcom = ServiceSettings.config.collectAsState().value.hasGedcom
    Text(stringResource(Res.string.tree_reload), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(Res.string.settings_reload_text), style = MaterialTheme.typography.bodyMedium)
    OutlinedButton(onClick = onReload) { Text(stringResource(Res.string.tree_reload)) }
    if (hasGedcom) {
        HorizontalDivider()
        Text(stringResource(Res.string.settings_export_title), style = MaterialTheme.typography.titleMedium)
    }
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        if (hasGedcom) {
            OutlinedButton(onClick = { onAction(SettingsAction.OpenExport) }) { Text(stringResource(Res.string.tree_export_gedcom)) }
        }
        gedcomActions()
    }
    if (hasGedcom && uiState.isExportOpen) ExportDialog(uiState, onAction, selectedPerson)
}
