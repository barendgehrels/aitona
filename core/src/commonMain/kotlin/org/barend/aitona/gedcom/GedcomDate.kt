package org.barend.aitona.gedcom

/*
 * GEDCOM date and age handling, ported from ga_date.pas.
 */

object DateCode {
    const val NORMAL = 0
    const val ABOUT = 1
    const val BEFORE = 2
    const val AFTER = 4
    const val BETWEEN = 8
    const val UNSURE = 16
    const val FROM = 32
    const val TO = 64
    const val FROM_TO = 128
    const val EST = 256
    const val CAL = 512
    const val INT = 1024
}

data class SimpleDate(
    val hasDate: Boolean = false,
    val bc: Boolean = false,
    val day: Int = 0,
    val month: Int = 0,
    val year: Int = 0,
)

data class GedcomDate(
    val hasEvent: Boolean = false,
    /** Combination of [DateCode] flags */
    val code: Int = DateCode.NORMAL,
    val date: SimpleDate = SimpleDate(),
    /** Only used with BETWEEN and FROM .. TO */
    val date2: SimpleDate = SimpleDate(),
) {
    fun has(flag: Int) = (code and flag) == flag && flag != 0

    companion object {
        val NONE = GedcomDate()
    }
}

object AgeCode {
    const val NONE = 0
    const val CHILD = 1
    const val INFANT = 2
    const val STILLBORN = 3
}

data class GedcomAge(val code: Int = AgeCode.NONE, val year: Int = 0, val month: Int = 0, val day: Int = 0)

/** The English GEDCOM month abbreviations, "JAN" to "DEC" */
val GEDCOM_MONTHS = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")
private val GEDCOM_MONTHS_FRENCH =
    listOf("VEND", "BRUM", "FRIM", "NIVO", "PLUV", "VENT", "GERM", "FLOR", "PRAI", "MESS", "THER", "FRUC", "COMP")
private val GEDCOM_MONTHS_HEBREW =
    listOf("TSH", "CSH", "KSL", "TVT", "SHV", "ADR", "ADS", "NSN", "IYR", "SVN", "TMZ", "AAV", "ELL")
private val MONTHS_FULL = listOf(
    "JANUARY", "FEBRUARY", "MARCH", "APRIL", "MAY", "JUNE",
    "JULY", "AUGUST", "SEPTEMBER", "OCTOBER", "NOVEMBER", "DECEMBER",
)

fun isLeapYear(year: Int) = year % 4 == 0 && (year % 100 != 0 || year % 400 == 0)

fun daysInMonth(month: Int, year: Int): Int = when (month) {
    2 -> if (isLeapYear(year)) 29 else 28
    1, 3, 5, 7, 8, 10, 12 -> 31
    else -> 30
}

private fun splitWords(s: String): List<String> = s.trim().split(' ').filter { it.isNotEmpty() }

private fun parseMonth(s: String): Int? {
    val u = s.uppercase()
    for (list in listOf(GEDCOM_MONTHS, GEDCOM_MONTHS_FRENCH, GEDCOM_MONTHS_HEBREW, MONTHS_FULL)) {
        val i = list.indexOf(u)
        if (i >= 0) return i + 1
    }
    return null
}

private const val BC_STRING = "B.C."

/** Year, e.g. "1712", "1712/13" (takes 1712) or "44B.C." */
private fun parseYear(input: String): Pair<Int, Boolean>? {
    var s = input
    var bc = false
    s.indexOf('/').let { if (it >= 0) s = s.substring(0, it) }
    s.indexOf(BC_STRING).let {
        if (it >= 0) {
            s = s.substring(0, it)
            bc = true
        }
    }
    val v = s.toIntOrNull() ?: return null
    return if (v in 0..9999) v to bc else null
}

/**
 * Year only, month year, or day month year. [sameYearAs]: the other date of a range, which gives
 * the year (and B.C.) of a day month without one: "BET 15 JUN AND 28 SEP 1592" is in 1592.
 */
private fun parseSimpleDate(part: String, sameYearAs: SimpleDate? = null): SimpleDate {
    val list = splitWords(part)
    if (sameYearAs != null && sameYearAs.hasDate) {
        val year = sameYearAs.year
        when (list.size) {
            1 -> parseMonth(list[0])?.let { m -> return SimpleDate(true, sameYearAs.bc, 0, m, year) }
            2 -> {
                val m = parseMonth(list[1])
                val d = list[0].toIntOrNull()
                if (m != null && d != null && d > 0 && d <= daysInMonth(m, year)) {
                    return SimpleDate(true, sameYearAs.bc, d, m, year)
                }
            }
        }
    }
    when (list.size) {
        1 -> parseYear(list[0])?.let { (y, bc) -> return SimpleDate(true, bc, 0, 0, y) }
        2 -> {
            val m = parseMonth(list[0])
            val y = parseYear(list[1])
            if (m != null && y != null) return SimpleDate(true, y.second, 0, m, y.first)
        }
        3 -> {
            val m = parseMonth(list[1])
            val y = parseYear(list[2])
            val d = list[0].toIntOrNull()
            if (m != null && y != null && d != null && d > 0 && d <= daysInMonth(m, y.first)) {
                return SimpleDate(true, y.second, d, m, y.first)
            }
        }
    }
    return SimpleDate()
}

private val CODE_PREFIXES = listOf(
    "ABT" to DateCode.ABOUT, "ABOUT" to DateCode.ABOUT, "AB" to DateCode.ABOUT,
    "CA" to DateCode.ABOUT, "CIRCA" to DateCode.ABOUT,
    "AFT" to DateCode.AFTER, "AFTER" to DateCode.AFTER,
    "BEF" to DateCode.BEFORE, "BEFORE" to DateCode.BEFORE,
    "CAL" to DateCode.CAL, "EST" to DateCode.EST, "INT" to DateCode.INT,
    "BET" to DateCode.BETWEEN, "BT" to DateCode.BETWEEN, "BETWEEN" to DateCode.BETWEEN,
)

/**
 * Parses a GEDCOM date value. Also accepts some non-standard forms produced
 * by other programs (Legacy: "1771-1871", Famroots: "C.1771", "prob.").
 * Returns the parsed date; check [SimpleDate.hasDate] of [GedcomDate.date]
 * for success (see [parseGedcomDateOk]).
 */
fun parseGedcomDate(input: String): GedcomDate {
    var s = input

    // Remove <> from dates (like in LDS, e.g. <       1655>)
    if (s.length > 1 && s.first() == '<' && s.last() == '>') s = s.substring(1, s.length - 1)

    // Truncate dates as "INT 1995 (from estimated age)" at (
    val paren = s.indexOf('(')
    if (paren >= 0 && s.indexOf(')') >= 0) s = s.substring(0, paren)
    s = s.trim().uppercase()

    // Legacy family tree: 1771-1871 -> FROM 1771 TO 1871
    val dash = s.indexOf('-')
    if (dash >= 0) s = "FROM " + s.substring(0, dash) + " TO " + s.substring(dash + 1)

    // Famroots: C.1771 -> ABT 1771 (only at the start because of "B.C.")
    if (s.startsWith("C.")) s = "ABT " + s.substring(2)
    val prob = s.indexOf("PROB.")
    if (prob >= 0) s = s.substring(0, prob) + s.substring(prob + 5) + "?"

    var code = DateCode.NORMAL

    fun assignCode(abbreviation: String, c: Int): Boolean {
        if (s.startsWith("$abbreviation ")) {
            code = c
            s = s.substring(abbreviation.length + 1)
            return true
        }
        return false
    }

    val assigned = CODE_PREFIXES.any { (abbreviation, c) -> assignCode(abbreviation, c) }
    if (!assigned) {
        if (!(s.contains(" TO ") && assignCode("FROM", DateCode.FROM_TO))) {
            if (!assignCode("FROM", DateCode.FROM)) assignCode("TO", DateCode.TO)
        }
    }

    if (s.contains('?')) {
        code = code or DateCode.UNSURE
        s = s.replace("?", "")
    }

    // Remove spaces before B.C. -> "1234B.C."
    while (true) {
        val p = s.indexOf(" $BC_STRING")
        if (p < 1) break
        s = s.removeRange(p, p + 1)
    }

    var date = SimpleDate()
    var date2 = SimpleDate()

    fun secondDate(separator: String) {
        var p = s.indexOf(" $separator ")
        var len = separator.length + 2
        if (p < 0) {
            p = s.indexOf('-')
            len = 1
        }
        if (p >= 0) {
            date2 = parseSimpleDate(s.substring(p + len))
            date = parseSimpleDate(s.substring(0, p), sameYearAs = date2)
        }
    }

    when {
        (code and DateCode.BETWEEN) != 0 -> secondDate("AND")
        (code and DateCode.FROM_TO) != 0 -> secondDate("TO")
        else -> date = parseSimpleDate(s)
    }
    return GedcomDate(hasEvent = true, code = code, date = date, date2 = date2)
}

/** Parses the age at event. Returns null if it is invalid. */
fun parseAge(input: String): GedcomAge? {
    var s = input.trim().uppercase()
    if (s.startsWith("<") || s.startsWith(">")) s = s.substring(1).trim()

    when (s) {
        "CHILD" -> return GedcomAge(AgeCode.CHILD)
        "INFANT" -> return GedcomAge(AgeCode.INFANT)
        "STILLBORN" -> return GedcomAge(AgeCode.STILLBORN)
    }

    s.toIntOrNull()?.let { if (it in 0 until 150) return GedcomAge(year = it, month = -99, day = -99) }

    var year = -99
    var month = -99
    var day = -99
    var ok = true
    for (part in splitWords(s)) {
        val value = part.dropLast(1).toIntOrNull() ?: -1
        when (part.lastOrNull()) {
            'Y' -> {
                year = value
                if (year == -1 || month != -99 || day != -99) ok = false
            }
            'M' -> {
                month = value
                if (month == -1 || day != -99) ok = false
            }
            'D' -> {
                day = value
                if (day == -1) ok = false
            }
            else -> ok = false
        }
    }
    return if (ok) GedcomAge(year = year, month = month, day = day) else null
}

private fun pad(value: Int, width: Int) = value.toString().padStart(width, '0')

private fun asSortDate(suffix: String, date: SimpleDate): String {
    var year = date.year
    var bc = ""
    if (date.bc) {
        // For the sort order, subtract from the largest 4-digit year.
        // The leading space makes BC dates sort first.
        year = 9999 - year
        bc = " bc"
    }
    return bc + pad(year, 4) + pad(date.month, 2) + pad(date.day, 2) + suffix
}

/** Sortable strings for a date (sort_date, sort_date2). */
fun gedcomDateToSortDate(d: GedcomDate): Pair<String, String> {
    var sortDate = ""
    var sortDate2 = ""
    if (d.date.hasDate) {
        val c = when {
            d.has(DateCode.BEFORE) -> "a"
            d.has(DateCode.TO) -> "b"
            d.has(DateCode.ABOUT) -> "f"
            d.has(DateCode.EST) -> "g"
            d.has(DateCode.CAL) -> "h"
            d.has(DateCode.INT) -> "i"
            d.has(DateCode.FROM) -> "j"
            d.has(DateCode.BETWEEN) -> "k"
            d.has(DateCode.AFTER) -> "m"
            else -> "e" // exact
        }
        sortDate = asSortDate(c, d.date)
    }
    if (d.date2.hasDate) sortDate2 = asSortDate("", d.date2)
    return sortDate to sortDate2
}

/** Sort order for an event without a date, based on its code. */
fun codeToSortDate(code: String): String = when (code) {
    "BIRT" -> "0000" // first
    "ADOP" -> "0001"
    "BAPM", "CHR" -> "0002"
    "FCOM" -> "0003"
    "EDUC" -> "X0001" // probably before marriage
    "GRAD" -> "X0002"
    "ENGA" -> "Y0001"
    "MARB" -> "Y0002"
    "MARC" -> "Y0003"
    "MARL" -> "Y0004"
    "MARR" -> "Y0005"
    "DIV" -> "Y0006"
    "DIVF" -> "Y0007"
    "ANUL" -> "Y0008"
    "DEAT" -> "Z001" // last
    "BURI", "CREM" -> "Z002"
    "WILL" -> "Z003"
    else -> "Z000"
}

/** Adds years, months and days, like Delphi's IncYear/IncMonth/IncDay. */
fun addToDate(date: SimpleDate, years: Int, months: Int, days: Int): SimpleDate {
    var y = date.year
    var m = maxOf(1, date.month)
    var d = maxOf(1, date.day)
    if (years > 0 || months > 0) {
        val totalMonths = (y * 12 + (m - 1)) + years * 12 + months
        y = totalMonths / 12
        m = totalMonths % 12 + 1
        d = minOf(d, daysInMonth(m, y))
    }
    if (days > 0) {
        val epochDay = toEpochDay(y, m, d) + days
        val (ny, nm, nd) = fromEpochDay(epochDay)
        y = ny
        m = nm
        d = nd
    }
    return date.copy(year = y, month = m, day = d)
}

// Civil date <-> day number (proleptic Gregorian), H. Hinnant's algorithm
internal fun toEpochDay(y0: Int, m: Int, d: Int): Long {
    val y = if (m <= 2) y0 - 1 else y0
    val era = (if (y >= 0) y else y - 399) / 400
    val yoe = y - era * 400
    val doy = (153 * (m + (if (m > 2) -3 else 9)) + 2) / 5 + d - 1
    val doe = yoe * 365 + yoe / 4 - yoe / 100 + doy
    return era.toLong() * 146097 + doe - 719468
}

internal fun fromEpochDay(z0: Long): Triple<Int, Int, Int> {
    val z = z0 + 719468
    val era = (if (z >= 0) z else z - 146096) / 146097
    val doe = (z - era * 146097).toInt()
    val yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365
    val doy = doe - (365 * yoe + yoe / 4 - yoe / 100)
    val mp = (5 * doy + 2) / 153
    val d = doy - (153 * mp + 2) / 5 + 1
    val m = if (mp < 10) mp + 3 else mp - 9
    val y = (yoe + era * 400).toInt() + if (m <= 2) 1 else 0
    return Triple(y, m, d)
}

/**
 * Sort date for an event, from its date, or else from birth date plus age,
 * or else relative on age, or else on the event code.
 */
fun dateAgeToSortDate(code: String, date: String, age: String, current: Boolean, birth: GedcomDate): String {
    if (date.isNotEmpty()) {
        val d = parseGedcomDate(date)
        if (d.hasEvent) return gedcomDateToSortDate(d).first
    }

    val a = if (age.isNotEmpty()) parseAge(age) else null
    if (a != null && birth.date.hasDate) {
        val d = birth.copy(date = addToDate(birth.date, maxOf(0, a.year), maxOf(0, a.month), maxOf(0, a.day)))
        return gedcomDateToSortDate(d).first
    }
    if (a != null) {
        return "y" + pad(maxOf(0, a.year), 3) + "m" + pad(maxOf(0, a.month), 3) + "d" + pad(maxOf(0, a.day), 3)
    }
    if (current) return "Z1000"
    return codeToSortDate(code)
}
