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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import org.barend.aitona.foundation.UiText
import org.barend.aitona.foundation.text
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.button_cancel
import org.barend.aitona.resources.button_link
import org.barend.aitona.resources.button_unlink
import org.barend.aitona.resources.family_new
import org.barend.aitona.resources.family_new_without_partner
import org.barend.aitona.resources.family_of_birth_of
import org.barend.aitona.resources.label_in
import org.barend.aitona.resources.link_chosen
import org.barend.aitona.resources.link_no_results
import org.barend.aitona.resources.link_search
import org.barend.aitona.resources.link_title
import org.barend.aitona.resources.owner_family_with
import org.barend.aitona.resources.owner_family_without_partner
import org.barend.aitona.tree.RelationLink
import org.jetbrains.compose.resources.stringResource

/** Someone in the tree, while they are chosen to become a relative of the shown individual */
data class LinkDraft(
    /** The individual whose details are shown */
    val individual: Int,
    /** Their name, for the title */
    val name: String,
    val kind: RelativeKind,
    val query: String = "",
    /** The search results; null before a search */
    val results: List<RelationLink>? = null,
    /** The one chosen */
    val other: RelationLink? = null,
    /**
     * The families to choose from (null: the default, as with a new relative): for a child or a
     * partner the individual's own, for a father or mother the other's
     */
    val familyOptions: List<Int?> = emptyList(),
    /** The partner in each family of [familyOptions], by name; absent when there is none */
    val partnerOfFamily: Map<Int, String> = emptyMap(),
    val family: Int? = null,
) {
    val request: LinkRelativeRequest? get() = other?.let { LinkRelativeRequest(individual, kind, it.id, family) }
}

/** Taking the individual out of a family: what to confirm */
data class UnlinkConfirmation(val individual: Int, val family: Int, val text: UiText)

/** Search someone in the tree, choose them and the family; then link them */
@Composable
fun LinkEditor(
    draft: LinkDraft,
    isSaving: Boolean,
    onSearch: (String) -> Unit,
    onChoose: (RelationLink) -> Unit,
    onFamily: (Int?) -> Unit,
    onSave: () -> Unit,
    onCancel: () -> Unit,
) {
    Dialog(onDismissRequest = { if (!isSaving) onCancel() }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth(0.95f).widthIn(max = 640.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.link_title, stringResource(relativeLabel(draft.kind)), draft.name), style = MaterialTheme.typography.titleLarge)
                OutlinedTextField(
                    draft.query, onSearch, label = { Text(stringResource(Res.string.link_search)) },
                    singleLine = true, enabled = !isSaving, modifier = Modifier.fillMaxWidth(),
                )
                val results = draft.results
                if (results != null) {
                    Column(Modifier.heightIn(max = 240.dp).verticalScroll(rememberScrollState())) {
                        if (results.isEmpty()) {
                            Text(stringResource(Res.string.link_no_results), style = MaterialTheme.typography.bodySmall, fontStyle = FontStyle.Italic, color = Color.Gray)
                        }
                        for (link in results) {
                            Text(
                                link.text,
                                color = if (link.id == draft.other?.id) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.primary,
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.fillMaxWidth().clickable(enabled = !isSaving) { onChoose(link) }.padding(vertical = 4.dp),
                            )
                        }
                    }
                }
                draft.other?.let { Text(stringResource(Res.string.link_chosen, it.text), style = MaterialTheme.typography.titleSmall) }
                if (draft.familyOptions.size > 1) {
                    Choice(
                        label = stringResource(Res.string.label_in),
                        selected = linkFamilyText(draft, draft.family),
                        options = draft.familyOptions,
                        text = { linkFamilyText(draft, it) },
                        onSelect = onFamily,
                        enabled = !isSaving,
                    )
                }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isSaving) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onCancel, enabled = !isSaving) { Text(stringResource(Res.string.button_cancel)) }
                    Button(onClick = onSave, enabled = !isSaving && draft.other != null) { Text(stringResource(Res.string.button_link)) }
                }
            }
        }
    }
}

/** A family to link in, by its partner; null: the default of the kind */
@Composable
private fun linkFamilyText(draft: LinkDraft, family: Int?): String = when {
    family != null -> draft.partnerOfFamily[family]?.let { stringResource(Res.string.owner_family_with, it) }
        ?: stringResource(Res.string.owner_family_without_partner)
    draft.kind == RelativeKind.FATHER || draft.kind == RelativeKind.MOTHER -> stringResource(Res.string.family_of_birth_of, draft.name)
    draft.kind == RelativeKind.CHILD -> stringResource(Res.string.family_new_without_partner)
    else -> stringResource(Res.string.family_new)
}

@Composable
fun UnlinkDialog(confirmation: UnlinkConfirmation, isSaving: Boolean, onConfirm: () -> Unit, onCancel: () -> Unit) {
    AlertDialog(
        onDismissRequest = { if (!isSaving) onCancel() },
        text = { Text(confirmation.text.text()) },
        confirmButton = { TextButton(onClick = onConfirm, enabled = !isSaving) { Text(stringResource(Res.string.button_unlink)) } },
        dismissButton = { TextButton(onClick = onCancel, enabled = !isSaving) { Text(stringResource(Res.string.button_cancel)) } },
    )
}
