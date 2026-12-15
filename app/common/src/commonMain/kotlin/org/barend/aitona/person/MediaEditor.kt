package org.barend.aitona.person

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.button_cancel
import org.barend.aitona.resources.button_save
import org.barend.aitona.resources.button_upload
import org.barend.aitona.resources.media_new_image
import org.barend.aitona.resources.media_new_file
import org.barend.aitona.resources.media_image
import org.barend.aitona.resources.media_file
import org.barend.aitona.resources.label_title
import org.barend.aitona.resources.label_date
import org.barend.aitona.resources.media_image_shared
import org.barend.aitona.resources.media_file_shared
import org.barend.aitona.resources.media_remove_image_shared_confirm
import org.barend.aitona.resources.media_remove_file_shared_confirm
import org.barend.aitona.resources.media_remove_image_confirm
import org.barend.aitona.resources.media_remove_file_confirm
import org.barend.aitona.foundation.text
import org.jetbrains.compose.resources.stringResource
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

/** A new file to upload with its title, or the title of one of the individual's files; or removing it */
@Composable
fun MediaEditor(
    draft: MediaDraft,
    isSaving: Boolean,
    onChange: (MediaDraft) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    /** The note icon: for a file stored already */
    notes: NoteAccess? = null,
) {
    Dialog(onDismissRequest = { if (!isSaving) onCancel() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth(0.95f).widthIn(max = 560.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val image = draft.isImage
                val title = when {
                    draft.isNew -> if (image) Res.string.media_new_image else Res.string.media_new_file
                    else -> if (image) Res.string.media_image else Res.string.media_file
                }
                Text(stringResource(title), style = MaterialTheme.typography.titleLarge)
                val small = MaterialTheme.typography.bodySmall
                Text(
                    if (draft.isNew) "${draft.name} · ${byteSize(draft.byteCount)}" else draft.name,
                    style = MaterialTheme.typography.bodyMedium,
                )
                val enabled = !isSaving
                OutlinedTextField(
                    draft.title, { onChange(draft.copy(title = it)) }, label = { Text(stringResource(Res.string.label_title)) },
                    singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth(),
                )
                DateField(stringResource(Res.string.label_date), draft.date, enabled) { onChange(draft.copy(date = it)) }
                notes?.let { NoteButton(it, draft.id?.let { id -> NoteTarget(media = id) }, enabled) }
                if (draft.shared) Text(stringResource(if (image) Res.string.media_image_shared else Res.string.media_file_shared), style = small)
                draft.problem?.let { Text(it.text(), color = MaterialTheme.colorScheme.error, style = small) }
                if (draft.confirmingDelete) {
                    val question = when {
                        draft.shared -> if (image) Res.string.media_remove_image_shared_confirm else Res.string.media_remove_file_shared_confirm
                        else -> if (image) Res.string.media_remove_image_confirm else Res.string.media_remove_file_confirm
                    }
                    Text(stringResource(question), color = MaterialTheme.colorScheme.error, style = small)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!draft.isNew) DeleteButton(onDelete, enabled)
                    if (isSaving) CircularProgressIndicator(Modifier.padding(start = 12.dp).size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onCancel, enabled = enabled) { Text(stringResource(Res.string.button_cancel)) }
                    Button(onClick = onSave, enabled = enabled && draft.isChanged && draft.problem == null && draft.isDateValid) {
                        Text(stringResource(if (draft.isNew) Res.string.button_upload else Res.string.button_save))
                    }
                }
            }
        }
    }
}
