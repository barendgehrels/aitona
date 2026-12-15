package org.barend.aitona.person

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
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
import org.barend.aitona.foundation.text
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.button_cancel
import org.barend.aitona.resources.event_common_only
import org.barend.aitona.resources.event_kinds_family
import org.barend.aitona.resources.event_kinds_individual
import org.barend.aitona.resources.event_kinds_own
import org.barend.aitona.resources.event_registered_partnership
import org.barend.aitona.resources.label_kind
import org.jetbrains.compose.resources.stringResource

/** The kinds of the picker: all, or the common ones and the one chosen */
internal fun pickerCodes(codes: List<String>, commonOnly: Boolean, current: String): List<String> =
    if (commonOnly) codes.filter { it in COMMON_EVENT_CODES || it == current } else codes

/**
 * The kind of an event, in groups: of the individual, of a family (a marriage), and the types of
 * one's own (an EVEN or FACT with a TYPE used before in the tree); at first only the common ones
 * (flwa_event_selection)
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EventKindPicker(
    draft: EventDraft,
    families: List<Int>,
    ownTypes: List<OwnEventType>,
    onSelect: (EventDraft) -> Unit,
    onCancel: () -> Unit,
) {
    var commonOnly by remember { mutableStateOf(draft.code in COMMON_EVENT_CODES) }
    Dialog(onDismissRequest = onCancel) {
        Surface(shape = RoundedCornerShape(8.dp), modifier = Modifier.widthIn(max = 640.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.label_kind), style = MaterialTheme.typography.titleLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(commonOnly, { commonOnly = it })
                    Text(stringResource(Res.string.event_common_only), style = MaterialTheme.typography.bodyMedium)
                }
                Column(Modifier.weight(1f, fill = false).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    val isCurrent = { code: String, ofFamily: Boolean -> code == draft.code && ofFamily == (draft.family != null) }
                    if (draft.canBeOfIndividual) {
                        Group(stringResource(Res.string.event_kinds_individual)) {
                            for (code in pickerCodes(INDIVIDUAL_EVENT_CODES, commonOnly, draft.code)) {
                                FilterChip(isCurrent(code, false), { onSelect(draft.withKind(code, ofFamily = false, families)) }, label = { Text(eventLabel(code).text()) })
                            }
                        }
                    }
                    if (draft.canBeOfFamily(families)) {
                        Group(stringResource(Res.string.event_kinds_family)) {
                            val partnership = isRegisteredPartnership(draft.code, draft.type)
                            for (code in pickerCodes(FAMILY_EVENT_CODES, commonOnly, draft.code)) {
                                if (code == "MARR") {
                                    // A marriage: plain, or a registered partnership (a MARR with its TYPE)
                                    FilterChip(
                                        isCurrent(code, true) && !partnership,
                                        { onSelect(draft.withKind(code, ofFamily = true, families, type = "")) },
                                        label = { Text(eventLabel(code).text()) },
                                    )
                                    FilterChip(
                                        partnership,
                                        { onSelect(draft.withKind(code, ofFamily = true, families, REGISTERED_PARTNERSHIP)) },
                                        label = { Text(stringResource(Res.string.event_registered_partnership)) },
                                    )
                                } else {
                                    FilterChip(isCurrent(code, true), { onSelect(draft.withKind(code, ofFamily = true, families)) }, label = { Text(eventLabel(code).text()) })
                                }
                            }
                        }
                    }
                    // A FACT is the individual's; an EVEN of one's own stays with the owner chosen
                    val own = ownTypes.filter { it.code == "EVEN" || draft.canBeOfIndividual }
                    if (own.isNotEmpty()) {
                        Group(stringResource(Res.string.event_kinds_own)) {
                            for (type in own) {
                                val ofFamily = type.code == "EVEN" && draft.family != null
                                FilterChip(
                                    draft.code == type.code && draft.type.trim() == type.type,
                                    { onSelect(draft.withKind(type.code, ofFamily, families, type.type)) },
                                    label = { Text(type.type) },
                                )
                            }
                        }
                    }
                }
                Row {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onCancel) { Text(stringResource(Res.string.button_cancel)) }
                }
            }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(title, style = MaterialTheme.typography.titleSmall)
        FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(6.dp)) { content() }
    }
}
