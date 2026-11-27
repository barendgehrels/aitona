package org.barend.aitona.person

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.button_cancel
import org.barend.aitona.resources.button_save
import org.barend.aitona.resources.button_remove
import org.barend.aitona.resources.names_title
import org.barend.aitona.resources.names_add
import org.barend.aitona.resources.names_removed_citations
import org.barend.aitona.resources.names_main
import org.barend.aitona.resources.names_number
import org.barend.aitona.resources.sources_cited
import org.barend.aitona.resources.label_given_names
import org.barend.aitona.resources.label_surname
import org.barend.aitona.resources.label_suffix
import org.barend.aitona.resources.move_up
import org.barend.aitona.resources.move_down
import org.barend.aitona.foundation.text
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.pluralStringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.barend.aitona.foundation.AppIcons

/**
 * The names of one individual, to change, add, remove and reorder; saved together. The first is
 * the main name, the one the tree shows.
 */
@Composable
fun NamesEditor(
    draft: NamesDraft,
    isSaving: Boolean,
    onChange: (NamesDraft) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    Dialog(onDismissRequest = { if (!isSaving) onCancel() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth(0.95f).widthIn(max = 820.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.names_title), style = MaterialTheme.typography.titleLarge)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for ((index, name) in draft.names.withIndex()) {
                        NameRow(index, name, draft, onChange, enabled = !isSaving)
                    }
                    TextButton(onClick = { onChange(draft.add()) }, enabled = !isSaving) {
                        Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(Res.string.names_add), Modifier.padding(start = 4.dp))
                    }
                }
                draft.problem?.let { Text(it.text(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (draft.removedCitations > 0) {
                    Text(
                        pluralStringResource(Res.plurals.names_removed_citations, draft.removedCitations, draft.removedCitations),
                        color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isSaving) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onCancel, enabled = !isSaving) { Text(stringResource(Res.string.button_cancel)) }
                    Button(onClick = onSave, enabled = !isSaving && draft.isChanged && draft.problem == null) { Text(stringResource(Res.string.button_save)) }
                }
            }
        }
    }
}

@Composable
private fun NameRow(index: Int, name: DraftName, draft: NamesDraft, onChange: (NamesDraft) -> Unit, enabled: Boolean) {
    Column {
        val label = if (index == 0) stringResource(Res.string.names_main) else stringResource(Res.string.names_number, index + 1)
        val sources = if (name.citations == 0) ""
        else " · " + pluralStringResource(Res.plurals.sources_cited, name.citations, name.citations)
        Text(label + sources, style = MaterialTheme.typography.labelMedium, color = if (index == 0) Color.Unspecified else Color.Gray)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedTextField(
                name.given, { onChange(draft.change(name.key, given = it)) },
                label = { Text(stringResource(Res.string.label_given_names)) }, singleLine = true, enabled = enabled, modifier = Modifier.weight(1.4f),
            )
            OutlinedTextField(
                name.surname, { onChange(draft.change(name.key, surname = it)) },
                label = { Text(stringResource(Res.string.label_surname)) }, singleLine = true, enabled = enabled, modifier = Modifier.weight(1f),
            )
            OutlinedTextField(
                name.suffix, { onChange(draft.change(name.key, suffix = it)) },
                label = { Text(stringResource(Res.string.label_suffix)) }, singleLine = true, enabled = enabled, modifier = Modifier.width(110.dp),
            )
            IconButton(onClick = { onChange(draft.move(name.key, -1)) }, enabled = enabled && index > 0) {
                Icon(AppIcons.Up, contentDescription = stringResource(Res.string.move_up))
            }
            IconButton(onClick = { onChange(draft.move(name.key, +1)) }, enabled = enabled && index < draft.names.lastIndex) {
                Icon(AppIcons.Down, contentDescription = stringResource(Res.string.move_down))
            }
            IconButton(onClick = { onChange(draft.remove(name.key)) }, enabled = enabled && draft.canRemove) {
                Icon(AppIcons.Delete, contentDescription = stringResource(Res.string.button_remove))
            }
        }
    }
}
