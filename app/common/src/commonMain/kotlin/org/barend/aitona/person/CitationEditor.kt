package org.barend.aitona.person

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import org.barend.aitona.foundation.text
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.button_cancel
import org.barend.aitona.resources.button_save
import org.barend.aitona.resources.citation_delete_confirm
import org.barend.aitona.resources.citation_new
import org.barend.aitona.resources.citation_no_sources
import org.barend.aitona.resources.citation_search
import org.barend.aitona.resources.citation_title
import org.barend.aitona.resources.label_for
import org.barend.aitona.resources.label_page
import org.barend.aitona.resources.label_quality
import org.barend.aitona.resources.label_source
import org.barend.aitona.resources.label_event_cited
import org.barend.aitona.resources.label_role
import org.barend.aitona.resources.button_copy
import org.barend.aitona.resources.button_paste
import org.barend.aitona.resources.source_new
import org.barend.aitona.resources.source_edit
import org.barend.aitona.resources.note_target
import org.barend.aitona.resources.quality_0
import org.barend.aitona.resources.quality_1
import org.barend.aitona.resources.quality_2
import org.barend.aitona.resources.quality_3
import org.barend.aitona.resources.quality_none
import org.barend.aitona.tree.Relations
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

private val QUALITY_LABELS: Map<String, StringResource> = mapOf(
    "" to Res.string.quality_none,
    "0" to Res.string.quality_0,
    "1" to Res.string.quality_1,
    "2" to Res.string.quality_2,
    "3" to Res.string.quality_3,
)

/** The quality of a citation in words: "3: primary evidence" */
@Composable
fun qualityText(quality: String?): String = QUALITY_LABELS[quality.orEmpty()]?.let { stringResource(it) } ?: quality.orEmpty()

/**
 * One citation: for a new one, whom it belongs to and the source (searched in [sources], null
 * while they load); for both, page, quality, and the event and role cited. Saved or deleted on
 * its own. [onNewSource] and [onEditSource] open the source editor over this one; [onCopy] keeps
 * the citation, and [onPaste] (when one is kept) fills a new one with it.
 */
@Composable
fun CitationEditor(
    draft: CitationDraft,
    relations: Relations,
    person: PersonResponse?,
    sources: List<SourceSummary>?,
    isSaving: Boolean,
    onChange: (CitationDraft) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    onNewSource: (() -> Unit)? = null,
    onEditSource: ((Int) -> Unit)? = null,
    onCopy: (() -> Unit)? = null,
    onPaste: (() -> Unit)? = null,
) {
    Dialog(onDismissRequest = { if (!isSaving) onCancel() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth(0.95f).widthIn(max = 720.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (draft.isNew) Res.string.citation_new else Res.string.citation_title), style = MaterialTheme.typography.titleLarge)
                val enabled = !isSaving
                val targets = person?.let(::citationTargets).orEmpty()
                if (draft.isNew && targets.size > 1) {
                    Choice(
                        label = stringResource(Res.string.label_for),
                        selected = citationTargetText(draft.target, relations, person),
                        options = targets,
                        text = { citationTargetText(it, relations, person) },
                        onSelect = { onChange(draft.copy(target = it)) },
                        enabled = enabled,
                    )
                } else if (draft.target != CitationTarget()) {
                    Text(citationTargetText(draft.target, relations, person), style = MaterialTheme.typography.bodyMedium)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(stringResource(Res.string.label_source), style = MaterialTheme.typography.labelMedium, modifier = Modifier.weight(1f))
                    if (onEditSource != null && draft.source > 0) {
                        TextButton(onClick = { onEditSource(draft.source) }, enabled = enabled) { Text(stringResource(Res.string.source_edit)) }
                    }
                    if (onNewSource != null && draft.isNew) {
                        TextButton(onClick = onNewSource, enabled = enabled) { Text(stringResource(Res.string.source_new)) }
                    }
                }
                if (draft.isNew) {
                    SourceSearch(draft, sources, enabled, onChange)
                } else {
                    Text(draft.sourceTitle.ifEmpty { "?" }, style = MaterialTheme.typography.bodyLarge)
                }
                OutlinedTextField(
                    draft.page, { onChange(draft.copy(page = it)) },
                    label = { Text(stringResource(Res.string.label_page)) }, singleLine = true, enabled = enabled,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        draft.eventType, { onChange(draft.copy(eventType = it)) },
                        label = { Text(stringResource(Res.string.label_event_cited)) }, singleLine = true, enabled = enabled,
                        modifier = Modifier.weight(1f),
                    )
                    OutlinedTextField(
                        draft.role, { onChange(draft.copy(role = it)) },
                        label = { Text(stringResource(Res.string.label_role)) }, singleLine = true, enabled = enabled,
                        modifier = Modifier.weight(1f),
                    )
                }
                Choice(
                    label = stringResource(Res.string.label_quality),
                    selected = qualityText(draft.quality),
                    options = listOf("") + CITATION_QUALITIES,
                    text = { qualityText(it) },
                    onSelect = { onChange(draft.copy(quality = it)) },
                    enabled = enabled,
                )
                draft.problem?.takeIf { draft.source > 0 || !draft.isNew }?.let {
                    Text(it.text(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (draft.confirmingDelete) {
                    Text(stringResource(Res.string.citation_delete_confirm), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!draft.isNew) {
                        DeleteButton(onDelete, enabled)
                    }
                    if (onCopy != null && draft.source > 0) {
                        TextButton(onClick = onCopy, enabled = enabled) { Text(stringResource(Res.string.button_copy)) }
                    }
                    if (onPaste != null && draft.isNew) {
                        TextButton(onClick = onPaste, enabled = enabled) { Text(stringResource(Res.string.button_paste)) }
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

/** A search field and the sources whose title, abbreviation or author has every word of it */
@Composable
private fun SourceSearch(draft: CitationDraft, sources: List<SourceSummary>?, enabled: Boolean, onChange: (CitationDraft) -> Unit) {
    var query by remember { mutableStateOf("") }
    if (draft.source > 0) {
        Text(draft.sourceTitle, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.clickable(enabled = enabled) {
            onChange(draft.copy(source = 0, sourceTitle = ""))
        })
        return
    }
    if (sources == null) {
        CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
        return
    }
    if (sources.isEmpty()) {
        Text(stringResource(Res.string.citation_no_sources), style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        return
    }
    OutlinedTextField(
        query, { query = it }, label = { Text(stringResource(Res.string.citation_search)) }, singleLine = true, enabled = enabled,
        modifier = Modifier.fillMaxWidth(),
    )
    val found = searchSources(sources, query)
    LazyColumn(Modifier.fillMaxWidth().heightIn(max = 220.dp)) {
        items(found, key = { it.id }) { source ->
            Text(
                sourceTitle(source),
                style = MaterialTheme.typography.bodyMedium,
                modifier = Modifier.fillMaxWidth().clickable(enabled = enabled) {
                    onChange(draft.copy(source = source.id, sourceTitle = sourceTitle(source)))
                }.padding(vertical = 6.dp),
            )
        }
    }
}

/** Whom a citation belongs to, in words: the individual, "Name: …", an event with its date, or "Note: …" */
@Composable
internal fun citationTargetText(target: CitationTarget, relations: Relations, person: PersonResponse?): String {
    target.name?.let { return noteTargetText(NoteTarget(name = it), relations, person) }
    target.event?.let { return noteTargetText(NoteTarget(event = it), relations, person) }
    target.note?.let { id ->
        val note = person?.let(::allNotes)?.firstOrNull { it.note.id == id }?.note ?: return "?"
        return stringResource(Res.string.note_target, noteBeginning(note))
    }
    return noteTargetText(NoteTarget(), relations, person)
}
