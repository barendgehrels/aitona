package org.barend.aitona.foundation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import org.barend.aitona.gedcom.DateModifier
import org.barend.aitona.gedcom.DateNames
import org.barend.aitona.gedcom.ENGLISH_DATE_NAMES
import org.barend.aitona.gedcom.displayDate
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.date_pattern_after
import org.barend.aitona.resources.date_pattern_before
import org.barend.aitona.resources.date_pattern_between
import org.barend.aitona.resources.date_pattern_calculated
import org.barend.aitona.resources.date_pattern_estimated
import org.barend.aitona.resources.date_pattern_exact
import org.barend.aitona.resources.date_pattern_from
import org.barend.aitona.resources.date_pattern_from_to
import org.barend.aitona.resources.date_pattern_about
import org.barend.aitona.resources.date_pattern_until
import org.barend.aitona.resources.month_short_1
import org.barend.aitona.resources.month_short_2
import org.barend.aitona.resources.month_short_3
import org.barend.aitona.resources.month_short_4
import org.barend.aitona.resources.month_short_5
import org.barend.aitona.resources.month_short_6
import org.barend.aitona.resources.month_short_7
import org.barend.aitona.resources.month_short_8
import org.barend.aitona.resources.month_short_9
import org.barend.aitona.resources.month_short_10
import org.barend.aitona.resources.month_short_11
import org.barend.aitona.resources.month_short_12
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.stringResource

/**
 * The date names of the language in use, for [displayedDate]. Set by [DateDisplayLanguage], which
 * the root of the app has; English until then.
 */
object DateDisplayNames {
    var names: DateNames = ENGLISH_DATE_NAMES
}

/**
 * A date as people read it, in the language of the app: "van aug 1985 tot aug 1987". Only for
 * showing: the date itself stays as GEDCOM writes it, and the input screens show it that way.
 */
fun displayedDate(date: String): String = displayDate(date, DateDisplayNames.names)

private val MONTH_SHORT = listOf(
    Res.string.month_short_1, Res.string.month_short_2, Res.string.month_short_3, Res.string.month_short_4,
    Res.string.month_short_5, Res.string.month_short_6, Res.string.month_short_7, Res.string.month_short_8,
    Res.string.month_short_9, Res.string.month_short_10, Res.string.month_short_11, Res.string.month_short_12,
)

/** Puts the names of the language in use into [DateDisplayNames]. Put it in the root of each app. */
@Composable
fun DateDisplayLanguage() {
    // The patterns keep their %1$s and %2$s: they are passed on as the arguments, to be filled in later
    val one = "%1\$s"
    val two = "%2\$s"
    val names = DateNames(
        months = MONTH_SHORT.map { stringResource(it) },
        patterns = mapOf(
            DateModifier.EXACT to pattern(Res.string.date_pattern_exact, one),
            DateModifier.ABOUT to pattern(Res.string.date_pattern_about, one),
            DateModifier.BEFORE to pattern(Res.string.date_pattern_before, one),
            DateModifier.AFTER to pattern(Res.string.date_pattern_after, one),
            DateModifier.FROM to pattern(Res.string.date_pattern_from, one),
            DateModifier.TO to pattern(Res.string.date_pattern_until, one),
            DateModifier.BETWEEN to pattern(Res.string.date_pattern_between, one, two),
            DateModifier.FROM_TO to pattern(Res.string.date_pattern_from_to, one, two),
            DateModifier.ESTIMATED to pattern(Res.string.date_pattern_estimated, one),
            DateModifier.CALCULATED to pattern(Res.string.date_pattern_calculated, one),
        ),
    )
    SideEffect { DateDisplayNames.names = names }
}

@Composable
private fun pattern(resource: StringResource, vararg placeholders: String): String =
    stringResource(resource, *placeholders)
