package org.barend.aitona.person

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.button_cancel
import org.barend.aitona.resources.button_save
import org.barend.aitona.resources.event_new
import org.barend.aitona.resources.event_title
import org.barend.aitona.resources.label_for
import org.barend.aitona.resources.label_kind
import org.barend.aitona.resources.label_value
import org.barend.aitona.resources.label_type_required
import org.barend.aitona.resources.label_description
import org.barend.aitona.resources.label_date
import org.barend.aitona.resources.label_place
import org.barend.aitona.resources.label_age
import org.barend.aitona.resources.label_cause
import org.barend.aitona.resources.help_date_title
import org.barend.aitona.resources.date_title
import org.barend.aitona.resources.date_written_as
import org.barend.aitona.resources.button_use
import org.barend.aitona.resources.problem_date_invalid
import org.barend.aitona.resources.problem_age_invalid
import org.barend.aitona.resources.warning_age_birth
import org.barend.aitona.resources.birth_from_age
import org.barend.aitona.resources.label_wrong
import org.barend.aitona.resources.birth_from_age_husband
import org.barend.aitona.resources.birth_from_age_wife
import org.barend.aitona.resources.label_husband_age
import org.barend.aitona.resources.label_wife_age
import org.barend.aitona.gedcom.ageFitsBirth
import org.barend.aitona.gedcom.birthDateFromAge
import org.barend.aitona.resources.help_age_title
import org.barend.aitona.resources.event_delete_confirm
import org.barend.aitona.resources.event_delete_confirm_sources
import org.barend.aitona.resources.owner_family_with
import org.barend.aitona.resources.owner_family_without_partner_with
import org.barend.aitona.resources.owner_family_without_partner
import org.barend.aitona.resources.help_date_1
import org.barend.aitona.resources.help_date_2
import org.barend.aitona.resources.help_date_3
import org.barend.aitona.resources.help_date_4
import org.barend.aitona.resources.help_date_5
import org.barend.aitona.resources.help_date_6
import org.barend.aitona.resources.help_date_7
import org.barend.aitona.resources.help_age_1
import org.barend.aitona.resources.help_age_2
import org.barend.aitona.resources.help_age_3
import org.barend.aitona.resources.help_age_4
import org.barend.aitona.resources.help_age_5
import org.barend.aitona.foundation.text
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource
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
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.barend.aitona.foundation.AppIcons
import org.barend.aitona.tree.Relations

internal val DATE_HELP = listOf(
    Res.string.help_date_1, Res.string.help_date_2, Res.string.help_date_3, Res.string.help_date_4,
    Res.string.help_date_5, Res.string.help_date_6, Res.string.help_date_7,
)

private val AGE_HELP = listOf(
    Res.string.help_age_1, Res.string.help_age_2, Res.string.help_age_3, Res.string.help_age_4, Res.string.help_age_5,
)

/** One event: its kind, value, description, date, place, age and cause; saved or deleted on its own */
@Composable
fun EventEditor(
    draft: EventDraft,
    relations: Relations,
    /** The types of one's own for the kind picker */
    ownTypes: List<OwnEventType>,
    isSaving: Boolean,
    onChange: (EventDraft) -> Unit,
    onSave: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    /** The note icon: for an event stored already */
    notes: NoteAccess? = null,
) {
    Dialog(onDismissRequest = { if (!isSaving) onCancel() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth(0.95f).widthIn(max = 640.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(if (draft.isNew) Res.string.event_new else Res.string.event_title), style = MaterialTheme.typography.titleLarge)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val enabled = !isSaving
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (draft.isNew && relations.families.isNotEmpty()) {
                            Choice(
                                label = stringResource(Res.string.label_for),
                                selected = ownerText(draft.family, relations),
                                options = listOf<Int?>(null) + relations.families,
                                text = { ownerText(it, relations) },
                                onSelect = { onChange(draft.forFamily(it)) },
                                enabled = enabled,
                            )
                        } else if (draft.family != null) {
                            Text(ownerText(draft.family, relations), style = MaterialTheme.typography.bodyMedium)
                        }
                        var picking by remember { mutableStateOf(false) }
                        Column {
                            Text(stringResource(Res.string.label_kind), style = MaterialTheme.typography.labelMedium)
                            OutlinedButton(onClick = { picking = true }, enabled = enabled) { Text("${eventLabel(draft.code).text()} ▾") }
                        }
                        if (picking) {
                            EventKindPicker(draft, relations.families, ownTypes, onSelect = {
                                picking = false
                                onChange(it)
                            }, onCancel = { picking = false })
                        }
                    }
                    if (draft.hasValue || draft.attribute.isNotEmpty()) {
                        Field(stringResource(Res.string.label_value), draft.attribute, enabled) { onChange(draft.copy(attribute = it)) }
                    }
                    Field(stringResource(if (needsType(draft.code)) Res.string.label_type_required else Res.string.label_description), draft.type, enabled) {
                        onChange(draft.copy(type = it))
                    }
                    DateField(stringResource(Res.string.label_date), draft.date, enabled) { onChange(draft.copy(date = it)) }
                    Field(stringResource(Res.string.label_place), draft.place, enabled) { onChange(draft.copy(place = it)) }
                    // A family event has the ages of husband and wife; an age of its own only when it has one
                    val isFamilyEvent = draft.family != null
                    // The ages of a family: labelled by the sex of the partner they are about
                    val partners = draft.family?.let { relations.familyPartners[it] }
                    val husbandLabelIsHusband = isHusbandAge(true, partners?.husband?.sex)
                    val wifeLabelIsHusband = isHusbandAge(false, partners?.wife?.sex)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (!isFamilyEvent || draft.age.isNotEmpty()) {
                            AgeField(stringResource(Res.string.label_age), draft.age, enabled) { onChange(draft.copy(age = it)) }
                        }
                        if (isFamilyEvent) {
                            AgeField(stringResource(if (husbandLabelIsHusband) Res.string.label_husband_age else Res.string.label_wife_age), draft.husbandAge, enabled) { onChange(draft.copy(husbandAge = it)) }
                            AgeField(stringResource(if (wifeLabelIsHusband) Res.string.label_husband_age else Res.string.label_wife_age), draft.wifeAge, enabled) { onChange(draft.copy(wifeAge = it)) }
                        }
                        if (draft.code == "DEAT" || draft.cause.isNotEmpty()) {
                            OutlinedTextField(
                                draft.cause, { onChange(draft.copy(cause = it)) }, label = { Text(stringResource(Res.string.label_cause)) },
                                singleLine = true, enabled = enabled, modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    AgeNotes(draft.date, draft.age, Res.string.birth_from_age, relations.individual.birth)
                    WrongCheck(
                        draft.wrong, enabled,
                        notes = notes?.let { access -> { NoteButton(access, draft.id?.let { NoteTarget(event = it) }, enabled) } },
                    ) { onChange(draft.copy(wrong = it)) }
                    if (isFamilyEvent) {
                        AgeNotes(
                            draft.date, draft.husbandAge,
                            if (husbandLabelIsHusband) Res.string.birth_from_age_husband else Res.string.birth_from_age_wife,
                            partners?.husband?.birth,
                        )
                        AgeNotes(
                            draft.date, draft.wifeAge,
                            if (wifeLabelIsHusband) Res.string.birth_from_age_husband else Res.string.birth_from_age_wife,
                            partners?.wife?.birth,
                        )
                    }
                }
                draft.problem?.let { Text(it.text(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                if (draft.confirmingDelete) {
                    val question = if (draft.citations == 0) stringResource(Res.string.event_delete_confirm)
                    else pluralStringResource(Res.plurals.event_delete_confirm_sources, draft.citations, draft.citations)
                    Text(question, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (!draft.isNew) {
                        DeleteButton(onDelete, !isSaving)
                    }
                    if (isSaving) CircularProgressIndicator(Modifier.padding(start = 12.dp).size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onCancel, enabled = !isSaving) { Text(stringResource(Res.string.button_cancel)) }
                    Button(onClick = onSave, enabled = !isSaving && draft.isChanged && draft.problem == null) { Text(stringResource(Res.string.button_save)) }
                }
            }
        }
    }
}

/** The individual, or a family by its partner */
@Composable
internal fun ownerText(family: Int?, relations: Relations): String = when (family) {
    null -> relations.individual.text.substringBefore(" (")
    else -> relations.partnerOfFamily[family]?.let { stringResource(Res.string.owner_family_with, it.text.substringBefore(" (")) }
        ?: relations.childrenOfFamily[family].orEmpty().takeIf { it.isNotEmpty() }
            ?.let { children -> stringResource(Res.string.owner_family_without_partner_with, children.joinToString(", ")) }
        ?: stringResource(Res.string.owner_family_without_partner)
}

/**
 * A date: typed, or made in the date dialog (the calendar icon). Below it, while typing, what is
 * not a date, and a date that GEDCOM writes otherwise, with a button to write it so.
 */
@Composable
internal fun DateField(label: String, date: String, enabled: Boolean, modifier: Modifier = Modifier.fillMaxWidth(), onChange: (String) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    Column(modifier) {
        OutlinedTextField(
            date, onChange, label = { Text(label) },
            trailingIcon = {
                Row {
                    IconButton(onClick = { picking = true }, enabled = enabled) {
                        Icon(AppIcons.Calendar, contentDescription = stringResource(Res.string.date_title), tint = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Help(stringResource(Res.string.help_date_title), DATE_HELP)
                }
            },
            isError = !isValidDate(date),
            singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth(),
        )
        if (!isValidDate(date)) {
            Note(stringResource(Res.string.problem_date_invalid), isError = true)
        } else {
            standardDate(date)?.let { standard ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Note(stringResource(Res.string.date_written_as, standard), isError = false)
                    TextButton(onClick = { onChange(standard) }, enabled = enabled) { Text(stringResource(Res.string.button_use)) }
                }
            }
        }
    }
    if (picking) {
        DateDialog(date, onDone = {
            picking = false
            onChange(it)
        }, onCancel = { picking = false })
    }
}

@Composable
private fun AgeField(label: String, age: String, enabled: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(
        age, onChange, label = { Text(label) },
        trailingIcon = { Help(stringResource(Res.string.help_age_title), AGE_HELP) },
        isError = !isValidAge(age), singleLine = true, enabled = enabled, modifier = Modifier.width(180.dp),
    )
}

/**
 * Under an age: what is not an age, the birth date it gives ([born]), and a red warning when the
 * age does not fit the birth date of the person ([birth]). Nothing when it fits, or when the birth
 * date is not known.
 */
@Composable
private fun AgeNotes(date: String, age: String, born: StringResource, birth: String?) {
    if (!isValidAge(age)) {
        Note(stringResource(Res.string.problem_age_invalid), isError = true)
        return
    }
    birthDateFromAge(date, age)?.let { Note(stringResource(born, it), isError = false) }
    if (ageFitsBirth(date, age, birth) == false) Note(stringResource(Res.string.warning_age_birth, birth.orEmpty()), isError = true)
}

/** Known to be wrong: kept, to show it was looked at, but not used for the tree and the charts */
@Composable
internal fun WrongCheck(wrong: Boolean, enabled: Boolean, notes: (@Composable () -> Unit)? = null, onChange: (Boolean) -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        notes?.invoke()
        Checkbox(wrong, onChange, enabled = enabled)
        Text(stringResource(Res.string.label_wrong), style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
private fun Note(text: String, isError: Boolean) {
    Text(
        text, style = MaterialTheme.typography.bodySmall,
        color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
    )
}

@Composable
private fun Field(label: String, value: String, enabled: Boolean, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, enabled = enabled, modifier = Modifier.fillMaxWidth())
}

/** An info icon; a click shows how to fill in the field */
@Composable
internal fun Help(title: String, lines: List<StringResource>) {
    var open by remember { mutableStateOf(false) }
    Box {
        IconButton(onClick = { open = !open }) {
            Icon(AppIcons.Info, contentDescription = title, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            Column(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(title, style = MaterialTheme.typography.titleSmall)
                lines.forEach { Text(stringResource(it), style = MaterialTheme.typography.bodyMedium) }
            }
        }
    }
}

/** A button with the selected option; a click opens the list */
@Composable
internal fun <T> Choice(label: String, selected: String, options: List<T>, text: @Composable (T) -> String, onSelect: (T) -> Unit, enabled: Boolean) {
    var open by remember { mutableStateOf(false) }
    Column {
        Text(label, style = MaterialTheme.typography.labelMedium)
        Box {
            OutlinedButton(onClick = { open = true }, enabled = enabled) { Text("$selected ▾") }
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                for (option in options) {
                    DropdownMenuItem(text = { Text(text(option)) }, onClick = {
                        open = false
                        onSelect(option)
                    })
                }
            }
        }
    }
}
