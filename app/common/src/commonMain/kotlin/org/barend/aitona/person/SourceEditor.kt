package org.barend.aitona.person

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.barend.aitona.foundation.AppIcons
import org.barend.aitona.foundation.text
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.button_cancel
import org.barend.aitona.resources.button_remove
import org.barend.aitona.resources.button_save
import org.barend.aitona.resources.label_abbreviation
import org.barend.aitona.resources.label_address
import org.barend.aitona.resources.label_author
import org.barend.aitona.resources.label_call_number
import org.barend.aitona.resources.label_city
import org.barend.aitona.resources.label_country
import org.barend.aitona.resources.label_date
import org.barend.aitona.resources.label_events
import org.barend.aitona.resources.label_media_type
import org.barend.aitona.resources.label_name
import org.barend.aitona.resources.label_place
import org.barend.aitona.resources.label_publication
import org.barend.aitona.resources.label_repository
import org.barend.aitona.resources.label_text
import org.barend.aitona.resources.label_title
import org.barend.aitona.resources.repository_choose
import org.barend.aitona.resources.repository_delete_confirm
import org.barend.aitona.resources.repository_edit
import org.barend.aitona.resources.repository_new
import org.barend.aitona.resources.repository_used_by
import org.barend.aitona.resources.source_add_event
import org.barend.aitona.resources.source_cited_times
import org.barend.aitona.resources.source_delete_confirm
import org.barend.aitona.resources.source_events
import org.barend.aitona.resources.source_new
import org.barend.aitona.resources.source_repositories
import org.barend.aitona.resources.source_title
import org.jetbrains.compose.resources.stringResource

/**
 * A source with all its fields, the events it records, and the repositories it is in (each
 * chosen from [repositories], null while they load). A repository can be made or changed here
 * too: [onNewRepository] and [onEditRepository] open its editor over this one.
 */
@Composable
fun SourceEditor(
    draft: SourceDraft,
    repositories: List<RepositorySummary>?,
    isSaving: Boolean,
    onChange: (SourceDraft) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    onNewRepository: (forRow: Int) -> Unit,
    onEditRepository: (id: Int, forRow: Int) -> Unit,
) {
    Dialog(onDismissRequest = { if (!isSaving) onCancel() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth(0.95f).widthIn(max = 820.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (draft.isNew) Res.string.source_new else Res.string.source_title), style = MaterialTheme.typography.titleLarge)
                val enabled = !isSaving
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field(stringResource(Res.string.label_title), draft.title, enabled, Modifier.weight(2f)) { onChange(draft.copy(title = it)) }
                        Field(stringResource(Res.string.label_abbreviation), draft.abbreviation, enabled, Modifier.weight(1f)) { onChange(draft.copy(abbreviation = it)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field(stringResource(Res.string.label_author), draft.author, enabled, Modifier.weight(1f)) { onChange(draft.copy(author = it)) }
                        Field(stringResource(Res.string.label_publication), draft.publication, enabled, Modifier.weight(1f)) { onChange(draft.copy(publication = it)) }
                    }
                    OutlinedTextField(
                        draft.text, { onChange(draft.copy(text = it)) }, label = { Text(stringResource(Res.string.label_text)) },
                        minLines = 2, maxLines = 6, enabled = enabled, modifier = Modifier.fillMaxWidth(),
                    )
                    HorizontalDivider()
                    Text(stringResource(Res.string.source_events), style = MaterialTheme.typography.titleSmall)
                    for (row in draft.events) {
                        val event = row.event
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Field(stringResource(Res.string.label_events), event.events, enabled, Modifier.weight(1.2f)) { value ->
                                onChange(draft.changeEvent(row.key) { it.copy(events = value) })
                            }
                            DateField(stringResource(Res.string.label_date), event.date, enabled, Modifier.weight(1.2f)) { value ->
                                onChange(draft.changeEvent(row.key) { it.copy(date = value) })
                            }
                            Field(stringResource(Res.string.label_place), event.place, enabled, Modifier.weight(1f)) { value ->
                                onChange(draft.changeEvent(row.key) { it.copy(place = value) })
                            }
                            IconButton(onClick = { onChange(draft.removeEvent(row.key)) }, enabled = enabled) {
                                Icon(AppIcons.Delete, contentDescription = stringResource(Res.string.button_remove))
                            }
                        }
                    }
                    AddButton(stringResource(Res.string.source_add_event), enabled) { onChange(draft.addEvent()) }
                    HorizontalDivider()
                    Text(stringResource(Res.string.source_repositories), style = MaterialTheme.typography.titleSmall)
                    for (row in draft.repositories) {
                        RepositoryRow(row, draft, repositories, enabled, onChange, onNewRepository, onEditRepository)
                    }
                    AddButton(stringResource(Res.string.label_repository), enabled && repositories != null) { onChange(draft.addRepository()) }
                }
                draft.problem?.let { Text(it.text(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (draft.citations > 0) {
                    Text(stringResource(Res.string.source_cited_times, draft.citations), style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
                if (draft.confirmingDelete) {
                    Text(stringResource(Res.string.source_delete_confirm), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Buttons(isSaving, canDelete = draft.canDelete, canSave = draft.isChanged && draft.problem == null, onDelete, onCancel, onSave)
            }
        }
    }
}

/** One repository of the source: chosen from the list (or made new), with the call number and the media type there */
@Composable
private fun RepositoryRow(
    row: DraftSourceRepository,
    draft: SourceDraft,
    repositories: List<RepositorySummary>?,
    enabled: Boolean,
    onChange: (SourceDraft) -> Unit,
    onNewRepository: (Int) -> Unit,
    onEditRepository: (Int, Int) -> Unit,
) {
    val repository = row.repository
    Column {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            if (repositories == null) {
                CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            } else {
                val chosen = repositories.firstOrNull { it.id == repository.repository }
                Choice(
                    label = stringResource(Res.string.label_repository),
                    selected = chosen?.let(::repositoryText) ?: stringResource(Res.string.repository_choose),
                    options = repositories.map { it.id },
                    text = { id -> repositories.firstOrNull { it.id == id }?.let(::repositoryText).orEmpty() },
                    onSelect = { id -> onChange(draft.changeRepository(row.key) { it.copy(repository = id) }) },
                    enabled = enabled,
                )
                if (chosen != null) {
                    TextButton(onClick = { onEditRepository(chosen.id, row.key) }, enabled = enabled) { Text(stringResource(Res.string.repository_edit)) }
                }
                TextButton(onClick = { onNewRepository(row.key) }, enabled = enabled) { Text(stringResource(Res.string.repository_new)) }
            }
            Spacer(Modifier.weight(1f))
            IconButton(onClick = { onChange(draft.removeRepository(row.key)) }, enabled = enabled) {
                Icon(AppIcons.Delete, contentDescription = stringResource(Res.string.button_remove))
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Field(stringResource(Res.string.label_call_number), repository.callNumber, enabled, Modifier.weight(1f)) { value ->
                onChange(draft.changeRepository(row.key) { it.copy(callNumber = value) })
            }
            MediaTypeField(repository.mediaType, enabled, Modifier.weight(1f)) { value ->
                onChange(draft.changeRepository(row.key) { it.copy(mediaType = value) })
            }
        }
    }
}

/** SOUR.REPO.CALN.MEDI: typed, or chosen from the GEDCOM media types */
@Composable
private fun MediaTypeField(value: String, enabled: Boolean, modifier: Modifier, onChange: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(
            value, onChange, label = { Text(stringResource(Res.string.label_media_type)) }, singleLine = true, enabled = enabled,
            trailingIcon = { IconButton(onClick = { open = true }, enabled = enabled) { Text("▾") } },
            modifier = Modifier.fillMaxWidth(),
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            for (type in listOf("") + SOURCE_MEDIA_TYPES) {
                DropdownMenuItem(text = { Text(type.ifEmpty { "-" }) }, onClick = {
                    open = false
                    onChange(type)
                })
            }
        }
    }
}

/** A repository: its name and its address */
@Composable
fun RepositoryEditor(
    draft: RepositoryDraft,
    isSaving: Boolean,
    onChange: (RepositoryDraft) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
) {
    Dialog(onDismissRequest = { if (!isSaving) onCancel() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth(0.9f).widthIn(max = 560.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (draft.id == null) Res.string.repository_new else Res.string.label_repository), style = MaterialTheme.typography.titleLarge)
                val enabled = !isSaving
                Field(stringResource(Res.string.label_name), draft.name, enabled, Modifier.fillMaxWidth()) { onChange(draft.copy(name = it)) }
                OutlinedTextField(
                    draft.address, { onChange(draft.copy(address = it)) }, label = { Text(stringResource(Res.string.label_address)) },
                    minLines = 1, maxLines = 3, enabled = enabled, modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Field(stringResource(Res.string.label_city), draft.city, enabled, Modifier.weight(1f)) { onChange(draft.copy(city = it)) }
                    Field(stringResource(Res.string.label_country), draft.country, enabled, Modifier.weight(1f)) { onChange(draft.copy(country = it)) }
                }
                draft.problem?.let { Text(it.text(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (draft.sources > 0) {
                    Text(stringResource(Res.string.repository_used_by, draft.sources), style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                }
                if (draft.confirmingDelete) {
                    Text(stringResource(Res.string.repository_delete_confirm), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Buttons(isSaving, canDelete = draft.canDelete, canSave = draft.isChanged && draft.problem == null, onDelete, onCancel, onSave)
            }
        }
    }
}

@Composable
private fun Field(label: String, value: String, enabled: Boolean, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, enabled = enabled, modifier = modifier)
}

@Composable
private fun AddButton(label: String, enabled: Boolean, onClick: () -> Unit) {
    TextButton(onClick = onClick, enabled = enabled) {
        Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
        Text(label, Modifier.padding(start = 4.dp))
    }
}

/** Delete (when it can go), Cancel and Save */
@Composable
private fun Buttons(isSaving: Boolean, canDelete: Boolean, canSave: Boolean, onDelete: () -> Unit, onCancel: () -> Unit, onSave: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        if (canDelete) DeleteButton(onDelete, !isSaving)
        if (isSaving) CircularProgressIndicator(Modifier.padding(start = 12.dp).size(20.dp), strokeWidth = 2.dp)
        Spacer(Modifier.weight(1f))
        TextButton(onClick = onCancel, enabled = !isSaving) { Text(stringResource(Res.string.button_cancel)) }
        Spacer(Modifier.width(4.dp))
        Button(onClick = onSave, enabled = !isSaving && canSave) { Text(stringResource(Res.string.button_save)) }
    }
}
