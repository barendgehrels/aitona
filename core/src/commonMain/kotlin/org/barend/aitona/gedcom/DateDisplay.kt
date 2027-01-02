package org.barend.aitona.gedcom

/*
 * A date as people read it, in their language: "van aug 1985 tot aug 1987" instead of
 * "FROM AUG 1985 TO AUG 1987". For display only: the stored date stays GEDCOM.
 */

/**
 * The words of the dates in one language: the short month names, January first, and for each kind
 * of date a pattern with %1$s (the date) and, for a range, %2$s (the second date).
 */
data class DateNames(val months: List<String>, val patterns: Map<DateModifier, String>)

/** English: used until the app gives the names of the user's language */
val ENGLISH_DATE_NAMES = DateNames(
    months = listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"),
    patterns = mapOf(
        DateModifier.EXACT to "%1\$s",
        DateModifier.ABOUT to "about %1\$s",
        DateModifier.BEFORE to "before %1\$s",
        DateModifier.AFTER to "after %1\$s",
        DateModifier.FROM to "from %1\$s",
        DateModifier.TO to "until %1\$s",
        DateModifier.BETWEEN to "between %1\$s and %2\$s",
        DateModifier.FROM_TO to "from %1\$s to %2\$s",
        DateModifier.ESTIMATED to "estimated %1\$s",
        DateModifier.CALCULATED to "calculated %1\$s",
    ),
)

/**
 * The date as people read it. A range shares what its two dates have in common: "from 1 JAN 1900
 * to 5 JAN 1900" is "from 1 to 5 Jan 1900", and "from 1 JAN 1900 to 5 MAR 1900" is "from 1 Jan to
 * 5 Mar 1900". Text that is not a date (a phrase in brackets, B.C.) is returned as it is.
 */
fun displayDate(text: String, names: DateNames = ENGLISH_DATE_NAMES): String {
    val parts = DateParts.of(text) ?: return text
    if (parts.first.year == null) return text
    val pattern = names.patterns[parts.modifier] ?: return text
    val (first, second) = if (parts.modifier.isRange) rangeTexts(parts.first, parts.second, names)
    else parts.first.displayed(names) to ""
    return pattern.replace("%1\$s", first).replace("%2\$s", second) + if (parts.unsure) "?" else ""
}

private fun rangeTexts(from: DatePart, to: DatePart, names: DateNames): Pair<String, String> {
    val sameYear = from.year != null && from.year == to.year
    val bothMonths = from.month in 1..12 && to.month in 1..12
    return when {
        !sameYear || !bothMonths -> from.displayed(names) to to.displayed(names)
        from.month == to.month && from.day > 0 && to.day > 0 ->
            from.displayed(names, withYear = false, withMonth = false) to to.displayed(names)
        else -> from.displayed(names, withYear = false) to to.displayed(names)
    }
}

private fun DatePart.displayed(names: DateNames, withYear: Boolean = true, withMonth: Boolean = true): String =
    listOfNotNull(
        day.takeIf { it > 0 && month in 1..12 }?.toString(),
        month.takeIf { withMonth && it in 1..12 }?.let { names.months[it - 1] },
        year?.takeIf { withYear }?.toString(),
    ).joinToString(" ")
