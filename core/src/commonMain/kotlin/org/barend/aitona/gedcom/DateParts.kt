package org.barend.aitona.gedcom

/*
 * A date in parts, as the date dialog edits it, and the birth date that an age at an event gives.
 * Ported from ga_datedialog.pas and ga_date.pas (GedcomDateAsString, DateAddAge).
 */

/** How a date is meant: on it, about it, before it, between two dates, ... */
enum class DateModifier(val code: Int, val gedcom: String) {
    EXACT(DateCode.NORMAL, ""),
    ABOUT(DateCode.ABOUT, "ABT"),
    BEFORE(DateCode.BEFORE, "BEF"),
    AFTER(DateCode.AFTER, "AFT"),
    FROM(DateCode.FROM, "FROM"),
    TO(DateCode.TO, "TO"),
    BETWEEN(DateCode.BETWEEN, "BET"),
    FROM_TO(DateCode.FROM_TO, "FROM"),
    ESTIMATED(DateCode.EST, "EST"),
    CALCULATED(DateCode.CAL, "CAL"),
    ;

    /** Between two dates, or from one to the other: the dialog asks for a second date */
    val isRange: Boolean get() = this == BETWEEN || this == FROM_TO

    /** The word between the two dates of a range */
    val separator: String get() = if (this == FROM_TO) "TO" else "AND"

    companion object {
        /** The modifier of a parsed date; INT (interpreted) is not one the dialog edits */
        fun of(code: Int): DateModifier? {
            if ((code and DateCode.INT) != 0) return null
            return entries.firstOrNull { it != EXACT && (code and it.code) == it.code } ?: EXACT
        }
    }
}

/** A year, perhaps with a month (1..12, 0 for none), perhaps with a day (1..31, 0 for none) */
data class DatePart(val year: Int? = null, val month: Int = 0, val day: Int = 0) {
    /** A year from 1 to 9999, a month only with it, a day only with a month and in it */
    val isValid: Boolean
        get() = year != null && year in 1..MAX_YEAR && month in 0..12 &&
            (day == 0 || (month > 0 && day in 1..daysInMonth(month, year)))

    /** "15 MAY 1995", "MAY 1995", "1995" */
    val gedcom: String
        get() = listOfNotNull(
            day.takeIf { it > 0 && month > 0 }?.toString(),
            month.takeIf { it in 1..12 }?.let { GEDCOM_MONTHS[it - 1] },
            year?.toString(),
        ).joinToString(" ")

    /** The first day it can mean */
    internal val firstDay: Long get() = toEpochDay(year ?: 0, month.coerceAtLeast(1), day.coerceAtLeast(1))

    /** The last day it can mean */
    internal val lastDay: Long
        get() {
            val y = year ?: 0
            val m = if (month > 0) month else 12
            return toEpochDay(y, m, if (day > 0) day else daysInMonth(m, y))
        }

    companion object {
        const val MAX_YEAR = 9999

        internal fun of(date: SimpleDate) = DatePart(date.year, date.month, date.day)
    }
}

/** A date as the date dialog has it: [second] only for a range */
data class DateParts(
    val modifier: DateModifier = DateModifier.EXACT,
    /** Not sure of it: GEDCOM gets a "?" */
    val unsure: Boolean = false,
    val first: DatePart = DatePart(),
    val second: DatePart = DatePart(),
) {
    /** Whether the date is complete: valid parts, and of a range the first before the second */
    val isValid: Boolean
        get() = first.isValid && (!modifier.isRange || (second.isValid && first.lastDay < second.firstDay))

    /** The date as GEDCOM writes it: "ABT 1850", "BET MAY 1850 AND 1852?"; empty without a year */
    val gedcom: String
        get() {
            if (first.year == null) return ""
            val words = listOfNotNull(
                modifier.gedcom.ifEmpty { null },
                first.gedcom,
                if (modifier.isRange) modifier.separator else null,
                if (modifier.isRange) second.gedcom.ifEmpty { null } else null,
            )
            return words.joinToString(" ") + if (unsure) "?" else ""
        }

    companion object {
        /**
         * The parts of a date as it is written: empty text gives empty parts; null for a text the
         * dialog cannot show (not a date, a date phrase, INT, B.C., or another calendar)
         */
        fun of(text: String): DateParts? {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return DateParts()
            if (trimmed.contains('(') || trimmed.contains('@') || trimmed.contains("B.C", ignoreCase = true)) return null
            val date = parseGedcomDate(trimmed)
            if (!date.date.hasDate) return null
            val modifier = DateModifier.of(date.code) ?: return null
            if (modifier.isRange && !date.date2.hasDate) return null
            return DateParts(
                modifier, unsure = date.has(DateCode.UNSURE),
                first = DatePart.of(date.date),
                second = if (modifier.isRange) DatePart.of(date.date2) else DatePart(),
            )
        }
    }
}

/** The days the birth can be on, as the age at an event gives them, and whether the event date is about */
private class BirthFromAge(val earliest: Long, val latest: Long, val about: Boolean, val precision: DatePart)

private fun birthFromAge(date: String, age: String): BirthFromAge? {
    val parts = DateParts.of(date) ?: return null
    if (!parts.first.isValid) return null
    val about = when (parts.modifier) {
        DateModifier.EXACT -> false
        DateModifier.ABOUT, DateModifier.ESTIMATED, DateModifier.CALCULATED -> true
        else -> return null
    }
    if (age.isBlank()) return null
    val a = parseAge(age) ?: return null
    if (a.code != AgeCode.NONE) return null
    val years = a.year.coerceAtLeast(0)
    val months = a.month.coerceAtLeast(0)
    val days = a.day.coerceAtLeast(0)
    // The finest unit of the age: born at most one of it before the latest date
    val latest = minus(parts.first.lastDay, years, months, days)
    val earliest = when {
        a.day >= 0 -> latest
        a.month >= 0 -> minus(parts.first.firstDay, years, months + 1, 0) + 1
        else -> minus(parts.first.firstDay, years + 1, 0, 0) + 1
    }
    return BirthFromAge(earliest, latest, about, parts.first)
}

/**
 * The birth date that the age at an event gives, as GEDCOM writes it: 42y on 15 MAY 1850 is
 * "BET 16 MAY 1807 AND 15 MAY 1808", 42y 3m 2d on it is "13 FEB 1808". As precise as the date.
 * Of a date about the event, about the birth; null when the date or the age does not give one
 * (no date, a range, before or after, CHILD, ...).
 */
fun birthDateFromAge(date: String, age: String): String? {
    val birth = birthFromAge(date, age) ?: return null
    fun text(epochDay: Long): String {
        val (y, m, d) = fromEpochDay(epochDay)
        return DatePart(y, if (birth.precision.month > 0) m else 0, if (birth.precision.day > 0) d else 0).gedcom
    }
    val from = text(birth.earliest)
    val to = text(birth.latest)
    val born = if (from == to) to else "BET $from AND $to"
    return if (birth.about) "ABT $to" else born
}

/**
 * Whether the age at an event fits the birth date [birth] of the person (GEDCOM, as written):
 * true when the birth date the age gives (see birthDateFromAge) can be [birth]. Null when there
 * is nothing to compare: no date or age that gives a birth, or no birth date of the person.
 */
fun ageFitsBirth(date: String, age: String, birth: String?): Boolean? {
    val implied = birthFromAge(date, age) ?: return null
    val born = DateParts.of(birth.orEmpty())?.takeIf { it.first.isValid } ?: return null
    val firstDay = born.first.firstDay
    val lastDay = if (born.modifier.isRange && born.second.isValid) born.second.lastDay else born.first.lastDay
    return firstDay <= implied.latest && lastDay >= implied.earliest
}

/** [epochDay] minus years, months and days; the day of the month kept as far as it goes */
private fun minus(epochDay: Long, years: Int, months: Int, days: Int): Long {
    val (y, m, d) = fromEpochDay(epochDay)
    val totalMonths = y * 12 + (m - 1) - years * 12 - months
    val ny = totalMonths.floorDiv(12)
    val nm = totalMonths.mod(12) + 1
    return toEpochDay(ny, nm, minOf(d, daysInMonth(nm, ny))) - days
}
