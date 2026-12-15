package org.barend.aitona.person

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.nav_tree
import org.barend.aitona.resources.name_type_none
import org.barend.aitona.resources.label_name_type
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.getValue
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.foundation.layout.Box
import org.barend.aitona.resources.button_cancel
import org.barend.aitona.resources.button_save
import org.barend.aitona.resources.button_remove
import org.barend.aitona.resources.names_title
import org.barend.aitona.resources.names_underscore
import org.barend.aitona.resources.names_add
import org.barend.aitona.resources.record_title
import org.barend.aitona.resources.label_sex
import org.barend.aitona.resources.label_xref
import org.barend.aitona.resources.label_restriction
import org.barend.aitona.resources.restriction_none
import org.barend.aitona.resources.restriction_confidential
import org.barend.aitona.resources.restriction_locked
import org.barend.aitona.resources.restriction_privacy
import org.barend.aitona.resources.refns_title
import org.barend.aitona.resources.label_refn
import androidx.compose.material3.HorizontalDivider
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
import androidx.compose.material3.FilterChip
import org.barend.aitona.resources.charts_fan
import org.barend.aitona.resources.charts_pedigree
import org.barend.aitona.resources.charts_family
import org.barend.aitona.resources.names_chart_name
import org.barend.aitona.resources.names_shown_in
import org.jetbrains.compose.resources.StringResource

/**
 * The names of one individual, to change, add, remove and reorder; saved together. The first is
 * the main name, the one the tree shows. Below them the user references (REFN), with their type.
 */
@Composable
fun NamesEditor(
    draft: NamesDraft,
    isSaving: Boolean,
    onChange: (NamesDraft) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
    /** The note icon of each name stored already */
    notes: NoteAccess? = null,
) {
    Dialog(onDismissRequest = { if (!isSaving) onCancel() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth(0.95f).widthIn(max = 820.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.names_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(Res.string.names_underscore), style = MaterialTheme.typography.bodySmall, color = Color.Gray)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    for ((index, name) in draft.names.withIndex()) {
                        NameRow(index, name, draft, onChange, enabled = !isSaving, notes = notes)
                    }
                    TextButton(onClick = { onChange(draft.add()) }, enabled = !isSaving) {
                        Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(Res.string.names_add), Modifier.padding(start = 4.dp))
                    }
                    ChartChoice(
                        stringResource(Res.string.names_shown_in), enabled = !isSaving, outputs = TREE_AND_CHART_LABELS,
                        isChecked = { !draft.useIn.isLeftOutOf(it) }, onCheck = { output, shown -> onChange(draft.show(output, shown)) },
                    )
                    HorizontalDivider()
                    Text(stringResource(Res.string.refns_title), style = MaterialTheme.typography.titleSmall)
                    for (refn in draft.refns) RefnRow(refn, draft, onChange, enabled = !isSaving)
                    TextButton(onClick = { onChange(draft.addRefn()) }, enabled = !isSaving) {
                        Icon(AppIcons.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text(stringResource(Res.string.label_refn), Modifier.padding(start = 4.dp))
                    }
                    HorizontalDivider()
                    RecordFields(draft, onChange, enabled = !isSaving)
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
private fun NameRow(index: Int, name: DraftName, draft: NamesDraft, onChange: (NamesDraft) -> Unit, enabled: Boolean, notes: NoteAccess?) {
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
            NameTypeField(name.type, { onChange(draft.change(name.key, type = it)) }, enabled, Modifier.width(150.dp))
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
        WrongCheck(
            name.wrong, enabled,
            notes = notes?.let { access -> { NoteButton(access, name.id?.let { NoteTarget(name = it) }, enabled) } },
        ) { onChange(draft.markWrong(name.key, it)) }
        if (draft.names.size > 1) {
            ChartChoice(
                stringResource(Res.string.names_chart_name), enabled,
                isChecked = { name.useIn.isUsedIn(it) }, onCheck = { output, checked -> onChange(draft.check(name.key, output, checked)) },
            )
        }
    }
}

/** The labels of the charts, in the order of their tabs */
private val CHART_LABELS: List<Pair<String, StringResource>> =
    listOf(USE_FAN to Res.string.charts_fan, USE_ANCESTORS to Res.string.charts_pedigree, USE_FAMILY to Res.string.charts_family)

/** The tree (unchecked: at the end, under "Left out"), then the charts: where an individual is shown */
private val TREE_AND_CHART_LABELS: List<Pair<String, StringResource>> = listOf(USE_TREE to Res.string.nav_tree) + CHART_LABELS

/** A check per output ([outputs]: the charts), after [label] */
@Composable
private fun ChartChoice(
    label: String,
    enabled: Boolean,
    isChecked: (String) -> Boolean,
    onCheck: (String, Boolean) -> Unit,
    outputs: List<Pair<String, StringResource>> = CHART_LABELS,
) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodySmall, color = Color.Gray)
        for ((output, chart) in outputs) {
            val checked = isChecked(output)
            FilterChip(
                selected = checked, onClick = { onCheck(output, !checked) }, enabled = enabled,
                label = { Text(stringResource(chart)) },
                leadingIcon = if (checked) ({ Text("✓") }) else null,
            )
        }
    }
}

/** The individual's own fields: sex, GEDCOM id, restriction, and the record numbers */
@Composable
private fun RecordFields(draft: NamesDraft, onChange: (NamesDraft) -> Unit, enabled: Boolean) {
    val record = draft.record
    fun change(block: (IndividualRecordEdit) -> IndividualRecordEdit) = onChange(draft.changeRecord(block))
    Text(stringResource(Res.string.record_title), style = MaterialTheme.typography.titleSmall)
    Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Choice(
            label = stringResource(Res.string.label_sex),
            selected = stringResource(sexLabel(record.sex)),
            options = listOf("M", "F", "U"),
            text = { stringResource(sexLabel(it)) },
            onSelect = { sex -> change { it.copy(sex = sex) } },
            enabled = enabled,
        )
        Choice(
            label = stringResource(Res.string.label_restriction),
            selected = stringResource(restrictionLabel(record.resn)),
            options = listOf("") + RESTRICTIONS,
            text = { stringResource(restrictionLabel(it)) },
            onSelect = { resn -> change { it.copy(resn = resn) } },
            enabled = enabled,
        )
        OutlinedTextField(
            record.xrefId, { value -> change { it.copy(xrefId = value) } },
            label = { Text(stringResource(Res.string.label_xref)) }, singleLine = true, enabled = enabled, modifier = Modifier.weight(1f),
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            record.rin, { value -> change { it.copy(rin = value) } },
            label = { Text("RIN") }, singleLine = true, enabled = enabled, modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            record.rfn, { value -> change { it.copy(rfn = value) } },
            label = { Text("RFN") }, singleLine = true, enabled = enabled, modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            record.afn, { value -> change { it.copy(afn = value) } },
            label = { Text("AFN") }, singleLine = true, enabled = enabled, modifier = Modifier.weight(1f),
        )
    }
}

private fun restrictionLabel(resn: String): StringResource = when (resn) {
    "confidential" -> Res.string.restriction_confidential
    "locked" -> Res.string.restriction_locked
    "privacy" -> Res.string.restriction_privacy
    else -> Res.string.restriction_none
}

/** One user reference: its value and whose it is (its type) */
@Composable
private fun RefnRow(refn: DraftRefn, draft: NamesDraft, onChange: (NamesDraft) -> Unit, enabled: Boolean) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedTextField(
            refn.value, { onChange(draft.changeRefn(refn.key, value = it)) },
            label = { Text(stringResource(Res.string.label_refn)) }, singleLine = true, enabled = enabled, modifier = Modifier.weight(1f),
        )
        OutlinedTextField(
            refn.type, { onChange(draft.changeRefn(refn.key, type = it)) },
            label = { Text(stringResource(Res.string.label_name_type)) }, singleLine = true, enabled = enabled, modifier = Modifier.weight(1f),
        )
        IconButton(onClick = { onChange(draft.removeRefn(refn.key)) }, enabled = enabled) {
            Icon(AppIcons.Delete, contentDescription = stringResource(Res.string.button_remove))
        }
    }
}

/** NAME.TYPE: typed, or chosen from the standard types (shown translated, stored as GEDCOM writes them) */
@Composable
private fun NameTypeField(type: String, onChange: (String) -> Unit, enabled: Boolean, modifier: Modifier) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        OutlinedTextField(
            type, onChange, label = { Text(stringResource(Res.string.label_name_type)) }, singleLine = true, enabled = enabled,
            trailingIcon = { IconButton(onClick = { open = true }, enabled = enabled) { Text("▾") } },
        )
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            DropdownMenuItem(text = { Text(stringResource(Res.string.name_type_none)) }, onClick = {
                open = false
                onChange("")
            })
            for (standard in NAME_TYPES) {
                DropdownMenuItem(text = { Text(nameTypeLabel(standard).text()) }, onClick = {
                    open = false
                    onChange(standard)
                })
            }
        }
    }
}
