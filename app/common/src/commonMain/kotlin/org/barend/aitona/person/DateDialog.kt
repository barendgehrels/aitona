package org.barend.aitona.person

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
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
import org.barend.aitona.gedcom.DateModifier
import org.barend.aitona.gedcom.DatePart
import org.barend.aitona.gedcom.DateParts
import org.barend.aitona.gedcom.daysInMonth
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.button_cancel
import org.barend.aitona.resources.button_ok
import org.barend.aitona.resources.date_after
import org.barend.aitona.resources.date_and
import org.barend.aitona.resources.date_about
import org.barend.aitona.resources.date_before
import org.barend.aitona.resources.date_between
import org.barend.aitona.resources.date_calculated
import org.barend.aitona.resources.date_estimated
import org.barend.aitona.resources.date_exact
import org.barend.aitona.resources.date_from
import org.barend.aitona.resources.date_from_to
import org.barend.aitona.resources.date_no_day
import org.barend.aitona.resources.date_no_month
import org.barend.aitona.resources.date_not_shown
import org.barend.aitona.resources.date_preview
import org.barend.aitona.resources.date_title
import org.barend.aitona.resources.date_to
import org.barend.aitona.resources.date_unsure
import org.barend.aitona.resources.date_until
import org.barend.aitona.resources.label_date_kind
import org.barend.aitona.resources.label_day
import org.barend.aitona.resources.label_month
import org.barend.aitona.resources.label_year
import org.barend.aitona.resources.month_1
import org.barend.aitona.resources.month_10
import org.barend.aitona.resources.month_11
import org.barend.aitona.resources.month_12
import org.barend.aitona.resources.month_2
import org.barend.aitona.resources.month_3
import org.barend.aitona.resources.month_4
import org.barend.aitona.resources.month_5
import org.barend.aitona.resources.month_6
import org.barend.aitona.resources.month_7
import org.barend.aitona.resources.month_8
import org.barend.aitona.resources.month_9
import org.jetbrains.compose.resources.stringResource

private val MONTHS = listOf(
    Res.string.month_1, Res.string.month_2, Res.string.month_3, Res.string.month_4, Res.string.month_5, Res.string.month_6,
    Res.string.month_7, Res.string.month_8, Res.string.month_9, Res.string.month_10, Res.string.month_11, Res.string.month_12,
)

/** The kinds of date, in the order of the list */
private val MODIFIERS = listOf(
    DateModifier.EXACT, DateModifier.ABOUT, DateModifier.BEFORE, DateModifier.AFTER, DateModifier.FROM, DateModifier.TO,
    DateModifier.BETWEEN, DateModifier.FROM_TO, DateModifier.ESTIMATED, DateModifier.CALCULATED,
)

@Composable
private fun DateModifier.text(): String = stringResource(
    when (this) {
        DateModifier.EXACT -> Res.string.date_exact
        DateModifier.ABOUT -> Res.string.date_about
        DateModifier.BEFORE -> Res.string.date_before
        DateModifier.AFTER -> Res.string.date_after
        DateModifier.FROM -> Res.string.date_from
        DateModifier.TO -> Res.string.date_until
        DateModifier.BETWEEN -> Res.string.date_between
        DateModifier.FROM_TO -> Res.string.date_from_to
        DateModifier.ESTIMATED -> Res.string.date_estimated
        DateModifier.CALCULATED -> Res.string.date_calculated
    },
)

/**
 * A date in parts: its kind (about, before, between ...), not sure, a year, a month and a day, and
 * a second date for a range; below it the date as GEDCOM writes it. OK gives that text.
 */
@Composable
fun DateDialog(date: String, onDone: (String) -> Unit, onCancel: () -> Unit) {
    val initial = remember(date) { DateParts.of(date) }
    var parts by remember(date) { mutableStateOf(initial ?: DateParts()) }
    Dialog(onDismissRequest = onCancel) {
        Surface(shape = RoundedCornerShape(8.dp), modifier = Modifier.widthIn(max = 560.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(Res.string.date_title), style = MaterialTheme.typography.titleLarge)
                if (initial == null) {
                    Text(stringResource(Res.string.date_not_shown, date), style = MaterialTheme.typography.bodySmall)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
                    Choice(
                        label = stringResource(Res.string.label_date_kind),
                        selected = parts.modifier.text(),
                        options = MODIFIERS,
                        text = { it.text() },
                        onSelect = { parts = parts.copy(modifier = it) },
                        enabled = true,
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(parts.unsure, { parts = parts.copy(unsure = it) })
                        Text(stringResource(Res.string.date_unsure), style = MaterialTheme.typography.bodyMedium)
                    }
                }
                val modifier = parts.modifier
                if (modifier.isRange) {
                    Text(stringResource(if (modifier == DateModifier.FROM_TO) Res.string.date_from else Res.string.date_between), style = MaterialTheme.typography.labelLarge)
                }
                PartFields(parts.first) { parts = parts.copy(first = it) }
                if (modifier.isRange) {
                    Text(stringResource(if (modifier == DateModifier.FROM_TO) Res.string.date_to else Res.string.date_and), style = MaterialTheme.typography.labelLarge)
                    PartFields(parts.second) { parts = parts.copy(second = it) }
                }
                Text(stringResource(Res.string.date_preview, parts.gedcom), style = MaterialTheme.typography.bodyLarge)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = onCancel) { Text(stringResource(Res.string.button_cancel)) }
                    Button(onClick = { onDone(parts.gedcom) }, enabled = parts.isValid) { Text(stringResource(Res.string.button_ok)) }
                }
            }
        }
    }
}

/** The year, the month and the day of one date; a day only with a month */
@Composable
private fun PartFields(part: DatePart, onChange: (DatePart) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.Bottom) {
        OutlinedTextField(
            part.year?.toString().orEmpty(),
            { text ->
                val digits = text.filter { it.isDigit() }.take(4)
                val year = digits.toIntOrNull()
                onChange(part.copy(year = year).fitted())
            },
            label = { Text(stringResource(Res.string.label_year)) },
            singleLine = true, modifier = Modifier.width(110.dp),
        )
        val noMonth = stringResource(Res.string.date_no_month)
        Choice(
            label = stringResource(Res.string.label_month),
            selected = if (part.month in 1..12) stringResource(MONTHS[part.month - 1]) else noMonth,
            options = (0..12).toList(),
            text = { if (it == 0) noMonth else stringResource(MONTHS[it - 1]) },
            onSelect = { onChange(part.copy(month = it, day = if (it == 0) 0 else part.day).fitted()) },
            enabled = part.year != null,
        )
        val noDay = stringResource(Res.string.date_no_day)
        Choice(
            label = stringResource(Res.string.label_day),
            selected = if (part.day > 0) part.day.toString() else noDay,
            options = (0..daysInMonth(part.month.coerceAtLeast(1), part.year ?: 2000)).toList(),
            text = { if (it == 0) noDay else it.toString() },
            onSelect = { onChange(part.copy(day = it)) },
            enabled = part.year != null && part.month > 0,
        )
    }
}

/** The day kept within the month (31 JAN to FEB: 28 or 29) */
private fun DatePart.fitted(): DatePart {
    if (day == 0 || month == 0) return this
    return copy(day = minOf(day, daysInMonth(month, year ?: 2000)))
}
