package org.barend.aitona.person

import org.barend.aitona.resources.Res
import org.barend.aitona.foundation.AppIcons
import org.barend.aitona.foundation.text
import org.barend.aitona.resources.button_cancel
import org.barend.aitona.resources.button_save
import org.barend.aitona.resources.label_for
import org.barend.aitona.resources.name_label
import org.barend.aitona.resources.note_new
import org.barend.aitona.resources.note_target_image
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
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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

/** What an editor needs to offer notes: how many notes [target] has, and a new one for it */
class NoteAccess(val count: (NoteTarget) -> Int, val add: (NoteTarget) -> Unit)

/** The icon that adds a note to [target] (not stored yet: [target] null), with the number of notes it has */
@Composable
internal fun NoteButton(access: NoteAccess, target: NoteTarget?, enabled: Boolean) {
    val count = target?.let(access.count) ?: 0
    Row(verticalAlignment = Alignment.CenterVertically) {
        IconButton(onClick = { target?.let(access.add) }, enabled = enabled && target != null) {
            Icon(AppIcons.Note, contentDescription = stringResource(Res.string.note_new))
        }
        if (count > 0) Text("$count", style = MaterialTheme.typography.bodyMedium)
    }
}

/** One note: its text, for the individual or one of their families, names or events; saved or deleted on its own */
@Composable
fun NoteEditor(
    draft: NoteDraft,
    relations: Relations,
    person: PersonResponse?,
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
                val targets = person?.let { noteTargets(it, relations.families) }.orEmpty()
                if (draft.isNew && targets.size > 1) {
                    Choice(
                        label = stringResource(Res.string.label_for),
                        selected = noteTargetText(draft.target, relations, person),
                        options = targets,
                        text = { noteTargetText(it, relations, person) },
                        onSelect = { onChange(draft.copy(target = it)) },
                        enabled = enabled,
                    )
                } else if (draft.target != NoteTarget()) {
                    Text(noteTargetText(draft.target, relations, person), style = MaterialTheme.typography.bodyMedium)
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
                        DeleteButton(onDelete, enabled)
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

/** Whom a note belongs to, in words: the individual, a family, "Name: …" or an event with its date */
@Composable
internal fun noteTargetText(target: NoteTarget, relations: Relations, person: PersonResponse?): String {
    target.name?.let { id ->
        val name = person?.names?.firstOrNull { it.id == id } ?: return "?"
        return stringResource(Res.string.name_label, nameLabel(name).text(), fullName(name))
    }
    target.event?.let { id ->
        val event = person?.events?.firstOrNull { it.id == id } ?: return "?"
        return listOf(eventTitle(event).text(), eventWhenAndWhere(event)).filter { it.isNotEmpty() }.joinToString(", ")
    }
    target.media?.let { id ->
        val media = person?.media?.firstOrNull { it.id == id } ?: return "?"
        return stringResource(Res.string.note_target_image, mediaTitle(media))
    }
    return ownerText(target.family, relations)
}
