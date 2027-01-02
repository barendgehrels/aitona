package org.barend.aitona.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import org.barend.aitona.gedcom.ExportScope
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.settings_export_scope_ascendants_of
import org.barend.aitona.resources.settings_export_scope_descendants_of
import org.barend.aitona.tree.RelationLink
import org.barend.aitona.resources.button_cancel
import org.barend.aitona.resources.settings_export_media
import org.barend.aitona.resources.settings_export_notes
import org.barend.aitona.resources.settings_export_scope
import org.barend.aitona.resources.settings_export_scope_ascendants
import org.barend.aitona.resources.settings_export_scope_descendants
import org.barend.aitona.resources.settings_export_scope_everyone
import org.barend.aitona.resources.settings_export_scope_hint
import org.barend.aitona.resources.settings_export_sources
import org.barend.aitona.resources.tree_export_gedcom
import org.barend.aitona.resources.tree_exporting
import org.jetbrains.compose.resources.stringResource

/**
 * The GEDCOM export: the scope (a branch needs the person selected in the tree), the switches, and
 * the export button. The file is saved when it is done; the dialog closes then.
 */
@Composable
fun ExportDialog(uiState: SettingsUiState, onAction: (SettingsAction) -> Unit, selectedPerson: RelationLink?) {
    AlertDialog(
        onDismissRequest = { if (!uiState.isExporting) onAction(SettingsAction.CloseExport) },
        title = { Text(stringResource(Res.string.tree_export_gedcom)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.settings_export_scope), style = MaterialTheme.typography.titleSmall)
                for (scope in ExportScope.entries) {
                    // A branch needs the person selected in the tree
                    val enabled = scope == ExportScope.EVERYONE || selectedPerson != null
                    Row(
                        Modifier.fillMaxWidth().selectable(
                            selected = uiState.scope == scope, enabled = enabled, role = Role.RadioButton,
                            onClick = { onAction(SettingsAction.SetScope(scope)) },
                        ),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        RadioButton(selected = uiState.scope == scope, onClick = null, enabled = enabled)
                        Text(scopeLabel(scope, selectedPerson), color = if (enabled) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (selectedPerson == null) {
                    Text(
                        stringResource(Res.string.settings_export_scope_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                SwitchRow(stringResource(Res.string.settings_export_media), uiState.media) { onAction(SettingsAction.SetMedia(it)) }
                SwitchRow(stringResource(Res.string.settings_export_notes), uiState.notes) { onAction(SettingsAction.SetNotes(it)) }
                SwitchRow(stringResource(Res.string.settings_export_sources), uiState.sources) { onAction(SettingsAction.SetSources(it)) }
            }
        },
        confirmButton = {
            val canExport = !uiState.isExporting && (uiState.scope == ExportScope.EVERYONE || selectedPerson != null)
            Button(onClick = { onAction(SettingsAction.ExportGedcom(selectedPerson?.id)) }, enabled = canExport) {
                Text(stringResource(if (uiState.isExporting) Res.string.tree_exporting else Res.string.tree_export_gedcom))
            }
        },
        dismissButton = {
            TextButton(onClick = { onAction(SettingsAction.CloseExport) }, enabled = !uiState.isExporting) {
                Text(stringResource(Res.string.button_cancel))
            }
        },
    )
}

@Composable
private fun SwitchRow(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().toggleable(value = checked, role = Role.Checkbox, onValueChange = onChange),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Checkbox(checked = checked, onCheckedChange = null)
        Text(label)
    }
}

/** The name of the selected person in the branches; the plain words without one (the branches are then disabled) */
@Composable
private fun scopeLabel(scope: ExportScope, person: RelationLink?): String = when (scope) {
    ExportScope.EVERYONE -> stringResource(Res.string.settings_export_scope_everyone)
    ExportScope.DESCENDANTS -> person?.let { stringResource(Res.string.settings_export_scope_descendants_of, it.text) }
        ?: stringResource(Res.string.settings_export_scope_descendants)
    ExportScope.ASCENDANTS -> person?.let { stringResource(Res.string.settings_export_scope_ascendants_of, it.text) }
        ?: stringResource(Res.string.settings_export_scope_ascendants)
}
