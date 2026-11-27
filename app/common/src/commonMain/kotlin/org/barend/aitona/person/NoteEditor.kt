package org.barend.aitona.person

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.button_cancel
import org.barend.aitona.resources.button_save
import org.barend.aitona.resources.button_delete
import org.barend.aitona.resources.label_for
import org.barend.aitona.resources.note_new
import org.barend.aitona.resources.note_title
import org.barend.aitona.resources.note_shared
import org.barend.aitona.resources.note_remove_shared_confirm
import org.barend.aitona.resources.note_delete_confirm
import org.barend.aitona.resources.note_delete_confirm_sources
import org.barend.aitona.resources.sources_cited
import org.jetbrains.compose.resources.stringResource
import org.jetbrains.compose.resources.pluralStringResource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.barend.aitona.tree.Relations

/** One note: its text, for the individual or one of their families; saved or deleted on its own */
@Composable
fun NoteEditor(
    draft: NoteDraft,
    relations: Relations,
    isSaving: Boolean,
    onChange: (NoteDraft) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    Dialog(onDismissRequest = { if (!isSaving) onCancel() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth(0.95f).widthIn(max = 720.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (draft.isNew) Res.string.note_new else Res.string.note_title), style = MaterialTheme.typography.titleLarge)
                val enabled = !isSaving
                if (draft.isNew && relations.families.isNotEmpty()) {
                    Choice(
                        label = stringResource(Res.string.label_for),
                        selected = ownerText(draft.family, relations),
                        options = listOf<Int?>(null) + relations.families,
                        text = { ownerText(it, relations) },
                        onSelect = { onChange(draft.copy(family = it)) },
                        enabled = enabled,
                    )
                } else if (draft.family != null) {
                    Text(ownerText(draft.family, relations), style = MaterialTheme.typography.bodyMedium)
                }
                OutlinedTextField(
                    draft.text, { onChange(draft.copy(text = it)) },
                    enabled = enabled, minLines = 6, maxLines = 18, modifier = Modifier.fillMaxWidth(),
                )
                val small = MaterialTheme.typography.bodySmall
                if (draft.shared) {
                    Text(stringResource(Res.string.note_shared), style = small)
                }
                if (draft.citations > 0) {
                    Text(pluralStringResource(Res.plurals.sources_cited, draft.citations, draft.citations), style = small)
                }
                if (draft.confirmingDelete) {
                    val question = when {
                        draft.shared -> stringResource(Res.string.note_remove_shared_confirm)
                        draft.citations > 0 -> pluralStringResource(Res.plurals.note_delete_confirm_sources, draft.citations, draft.citations)
                        else -> stringResource(Res.string.note_delete_confirm)
                    }
                    Text(question, color = MaterialTheme.colorScheme.error, style = small)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!draft.isNew) {
                        OutlinedButton(onClick = onDelete, enabled = enabled) { Text(stringResource(Res.string.button_delete)) }
                    }
                    if (isSaving) CircularProgressIndicator(Modifier.padding(start = 12.dp).size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onCancel, enabled = enabled) { Text(stringResource(Res.string.button_cancel)) }
                    Button(onClick = onSave, enabled = enabled && draft.isChanged && draft.problem == null) { Text(stringResource(Res.string.button_save)) }
                }
            }
        }
    }
}
