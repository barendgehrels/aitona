package org.barend.aitona.person

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.button_cancel
import org.barend.aitona.resources.button_delete
import org.barend.aitona.resources.delete_title
import org.barend.aitona.resources.delete_cannot_be_undone
import org.barend.aitona.resources.delete_with
import org.barend.aitona.resources.delete_family_goes
import org.barend.aitona.resources.delete_family_stays
import org.barend.aitona.resources.count_names
import org.barend.aitona.resources.count_events
import org.barend.aitona.resources.count_notes
import org.barend.aitona.resources.count_media
import org.barend.aitona.resources.count_sources_cited
import org.barend.aitona.foundation.UiText
import org.barend.aitona.foundation.text
import org.barend.aitona.foundation.uiText
import org.jetbrains.compose.resources.PluralStringResource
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
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import org.barend.aitona.tree.DeleteConfirmation

/** What goes with the individual, and what stays: deleted only after Delete */
@Composable
fun DeleteIndividualDialog(confirmation: DeleteConfirmation, isDeleting: Boolean, onConfirm: () -> Unit, onCancel: () -> Unit) {
    Dialog(onDismissRequest = { if (!isDeleting) onCancel() }) {
        Surface(shape = RoundedCornerShape(8.dp), modifier = Modifier.fillMaxWidth().widthIn(max = 560.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.delete_title, confirmation.name), style = MaterialTheme.typography.titleLarge)
                for (line in deleteLines(confirmation)) Text(line.text(), style = MaterialTheme.typography.bodyMedium)
                Text(stringResource(Res.string.delete_cannot_be_undone), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    if (isDeleting) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onCancel, enabled = !isDeleting) { Text(stringResource(Res.string.button_cancel)) }
                    Button(
                        onClick = onConfirm, enabled = !isDeleting,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                    ) { Text(stringResource(Res.string.button_delete)) }
                }
            }
        }
    }
}

private fun counted(count: Int, resource: PluralStringResource): UiText? =
    if (count == 0) null else UiText.Plural(resource, count)

/** The confirmation in sentences: what goes with them, which families go, which stay */
fun deleteLines(confirmation: DeleteConfirmation): List<UiText> {
    val preview = confirmation.preview
    val parts = listOfNotNull(
        counted(preview.names, Res.plurals.count_names),
        counted(preview.events, Res.plurals.count_events),
        counted(preview.notes, Res.plurals.count_notes),
        counted(preview.media, Res.plurals.count_media),
        counted(preview.citations, Res.plurals.count_sources_cited),
    )
    return buildList {
        if (parts.isNotEmpty()) add(uiText(Res.string.delete_with, UiText.Joined(parts)))
        for (family in confirmation.removedFamilies) add(uiText(Res.string.delete_family_goes, family))
        for (family in confirmation.keptFamilies) add(uiText(Res.string.delete_family_stays, family))
    }
}
