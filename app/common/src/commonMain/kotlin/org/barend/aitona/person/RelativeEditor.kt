package org.barend.aitona.person

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.button_cancel
import org.barend.aitona.resources.button_add
import org.barend.aitona.resources.label_in
import org.barend.aitona.resources.label_sex
import org.barend.aitona.resources.label_first_names
import org.barend.aitona.resources.label_surname
import org.barend.aitona.resources.label_birth_date
import org.barend.aitona.resources.label_birth_place
import org.barend.aitona.resources.label_death_date
import org.barend.aitona.resources.label_death_place
import org.barend.aitona.resources.family_new_without_partner
import org.barend.aitona.resources.family_new
import org.barend.aitona.resources.help_date_title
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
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

/** A new individual, related to the shown one as [RelativeDraft.kind] says: names, sex, birth and death */
@Composable
fun RelativeEditor(
    draft: RelativeDraft,
    relations: Relations,
    isSaving: Boolean,
    onChange: (RelativeDraft) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    Dialog(onDismissRequest = { if (!isSaving) onCancel() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth(0.95f).widthIn(max = 640.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                val of = relations.individual.text.substringBefore(" (")
                Text(stringResource(relativeTitle(draft.kind), of), style = MaterialTheme.typography.titleLarge)
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val enabled = !isSaving
                    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        val options = familyOptions(draft.kind, relations)
                        if (options.size > 1) {
                            Choice(
                                label = stringResource(Res.string.label_in),
                                selected = familyText(draft.kind, draft.family, relations),
                                options = options,
                                text = { familyText(draft.kind, it, relations) },
                                onSelect = { onChange(draft.copy(family = it)) },
                                enabled = enabled,
                            )
                        }
                        if (draft.hasSexChoice) {
                            Choice(
                                label = stringResource(Res.string.label_sex),
                                selected = stringResource(sexLabel(draft.sex)),
                                options = listOf("M", "F", "U"),
                                text = { stringResource(sexLabel(it)) },
                                onSelect = { onChange(draft.copy(sex = it)) },
                                enabled = enabled,
                            )
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Field(stringResource(Res.string.label_first_names), draft.given, enabled, Modifier.weight(1f)) { onChange(draft.copy(given = it)) }
                        Field(stringResource(Res.string.label_surname), draft.surname, enabled, Modifier.weight(1f)) { onChange(draft.copy(surname = it)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DateField(stringResource(Res.string.label_birth_date), draft.birthDate, enabled, Modifier.weight(1f)) { onChange(draft.copy(birthDate = it)) }
                        Field(stringResource(Res.string.label_birth_place), draft.birthPlace, enabled, Modifier.weight(1f)) { onChange(draft.copy(birthPlace = it)) }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        DateField(stringResource(Res.string.label_death_date), draft.deathDate, enabled, Modifier.weight(1f)) { onChange(draft.copy(deathDate = it)) }
                        Field(stringResource(Res.string.label_death_place), draft.deathPlace, enabled, Modifier.weight(1f)) { onChange(draft.copy(deathPlace = it)) }
                    }
                }
                draft.problem?.let { Text(it.text(), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isSaving) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onCancel, enabled = !isSaving) { Text(stringResource(Res.string.button_cancel)) }
                    Button(onClick = onSave, enabled = !isSaving && draft.problem == null) { Text(stringResource(Res.string.button_add)) }
                }
            }
        }
    }
}

/**
 * The families a new relative can go in: for a child all of the individual's families, for a
 * partner those without partner; and a new one (null)
 */
private fun familyOptions(kind: RelativeKind, relations: Relations): List<Int?> = when (kind) {
    RelativeKind.CHILD -> relations.families + listOf<Int?>(null)
    RelativeKind.PARTNER -> relations.families.filter { it !in relations.partnerOfFamily } + listOf<Int?>(null)
    else -> emptyList()
}

/** A family of the individual by its partner, or a new one */
@Composable
private fun familyText(kind: RelativeKind, family: Int?, relations: Relations): String = when {
    family != null -> ownerText(family, relations)
    kind == RelativeKind.CHILD -> stringResource(Res.string.family_new_without_partner)
    else -> stringResource(Res.string.family_new)
}

@Composable
private fun Field(label: String, value: String, enabled: Boolean, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(value, onChange, label = { Text(label) }, singleLine = true, enabled = enabled, modifier = modifier)
}

@Composable
private fun DateField(label: String, value: String, enabled: Boolean, modifier: Modifier, onChange: (String) -> Unit) {
    OutlinedTextField(
        value, onChange, label = { Text(label) }, singleLine = true, enabled = enabled, modifier = modifier,
        trailingIcon = { Help(stringResource(Res.string.help_date_title), DATE_HELP) },
    )
}
