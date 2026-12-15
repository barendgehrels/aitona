package org.barend.aitona.person

import kotlinx.serialization.Serializable
import org.barend.aitona.gedcom.DateParts
import org.barend.aitona.gedcom.parseAge
import org.barend.aitona.gedcom.parseGedcomDate

// Changing the events of an individual (the Studio, a user with EDIT), one at a time:
//   POST /person/event         with EventRequest: a new event (no id), or a change of one
//   POST /person/event/delete  with DeleteEventRequest
//   POST /event-types          the types of one's own in the tree (EventTypesResponse), for the picker
// The answer is the individual's new PersonResponse. An event belongs to the individual, or to
// one of the families in which they are husband or wife (a marriage).

const val PATH_PERSON_EVENT = "person/event"
const val PATH_PERSON_EVENT_DELETE = "person/event/delete"
const val PATH_EVENT_TYPES = "event-types"

/** The most different types of one's own that the picker gets */
const val MAX_OWN_EVENT_TYPES = 500

/** The longest value of an event field */
const val MAX_EVENT_FIELD_LENGTH = 500

@Serializable
data class EventRequest(
    /** The individual whose details are shown: the answer is theirs */
    val individual: Int,
    val event: EventEdit,
)

@Serializable
data class DeleteEventRequest(val individual: Int, val event: Int)

/** One event as the editor gives it. Empty texts are no value. */
@Serializable
data class EventEdit(
    /** Null for a new event */
    val id: Int? = null,
    /** A new family event: the family (one in which the individual is a partner); ignored for a change */
    val family: Int? = null,
    /** The GEDCOM tag: BIRT, OCCU, MARR, EVEN, ... */
    val code: String,
    /** The value of an attribute: "organist" for OCCU */
    val attribute: String = "",
    /** GEDCOM TYPE: what an EVEN is, or a description */
    val type: String = "",
    val date: String = "",
    val place: String = "",
    val age: String = "",
    val cause: String = "",
    /** Where it is used, or not: "fan, -family" (see UseIn.kt); null leaves it as it is, empty clears it */
    val useIn: String? = null,
    /** Of a family event: the age of the husband, and of the wife, at it (GEDCOM HUSB.AGE, WIFE.AGE) */
    val husbandAge: String = "",
    val wifeAge: String = "",
    /** Known to be wrong (kept, not used for the tree and the charts); null leaves it as it is */
    val wrong: Boolean? = null,
)

/** The events and attributes of an individual, as GEDCOM 5.5.1 has them */
val INDIVIDUAL_EVENT_CODES: List<String> = listOf(
    "BIRT", "CHR", "BAPM", "ADOP", "BARM", "BASM", "BLES", "CHRA", "CONF", "FCOM", "ORDN",
    "EDUC", "GRAD", "OCCU", "RETI", "RESI", "EMIG", "IMMI", "NATU", "CENS",
    "RELI", "NATI", "CAST", "TITL", "DSCR", "PROP", "SSN", "IDNO", "NCHI", "NMR",
    "PROB", "WILL", "DEAT", "BURI", "CREM", "EVEN", "FACT",
)

/** The events of a family */
val FAMILY_EVENT_CODES: List<String> =
    listOf("ENGA", "MARB", "MARC", "MARL", "MARS", "MARR", "DIV", "DIVF", "ANUL", "CENS", "RESI", "EVEN")

/** The events that most trees have: the picker shows only these, unless asked for all (ga_code.pas) */
val COMMON_EVENT_CODES: Set<String> =
    setOf("BIRT", "BAPM", "DEAT", "BURI", "CREM", "EDUC", "GRAD", "OCCU", "RESI", "ENGA", "MARR", "DIV")

/** A type of one's own: an EVEN or FACT with this TYPE somewhere in the tree */
@Serializable
data class OwnEventType(val code: String, val type: String)

@Serializable
data class EventTypesResponse(val types: List<OwnEventType>)

/** The attributes, which have a value (OCCU organist); FACT and EVEN have a TYPE instead */
val ATTRIBUTE_CODES: Set<String> =
    setOf("CAST", "DSCR", "EDUC", "IDNO", "NATI", "NCHI", "NMR", "OCCU", "PROP", "RELI", "SSN", "TITL", "FACT")

/**
 * The TYPE of a MARR that says it is a registered partnership (the Dutch geregistreerd partnerschap,
 * since 1998). Any other MARR type is shown as written; this one has its own title.
 */
const val REGISTERED_PARTNERSHIP = "registered partnership"

/** A MARR with the TYPE [REGISTERED_PARTNERSHIP] (in any case) */
fun isRegisteredPartnership(code: String?, type: String?): Boolean =
    code == "MARR" && type?.trim()?.equals(REGISTERED_PARTNERSHIP, ignoreCase = true) == true

/**
 * Whether the age in the husband's place ([slotIsHusband]) of a family event is labelled as a
 * husband's age: by the sex of the partner in that place, so that two men (or two women) are
 * husband and husband (wife and wife); by the place when the sex is not known.
 */
fun isHusbandAge(slotIsHusband: Boolean, sex: String?): Boolean = when (sex) {
    "M" -> true
    "F" -> false
    else -> slotIsHusband
}

/** EVEN and FACT say what they are in their TYPE */
fun needsType(code: String): Boolean = code == "EVEN" || code == "FACT"

/** What is wrong with an event; null when it can be saved */
fun eventProblem(event: EventEdit, isFamilyEvent: Boolean): EditProblem? {
    val codes = if (isFamilyEvent) FAMILY_EVENT_CODES else INDIVIDUAL_EVENT_CODES
    if (event.code !in codes) return EditProblem.UNKNOWN_EVENT_KIND
    if (needsType(event.code) && event.type.isBlank()) return EditProblem.EVENT_NEEDS_TYPE
    if (!isFamilyEvent && (event.husbandAge.isNotBlank() || event.wifeAge.isNotBlank())) return EditProblem.PARTNER_AGE_NOT_FAMILY
    val fields = listOf(event.attribute, event.type, event.date, event.place, event.age, event.cause, event.husbandAge, event.wifeAge)
    if (fields.any { it.length > MAX_EVENT_FIELD_LENGTH }) return EditProblem.EVENT_FIELD_TOO_LONG
    if (fields.any { f -> f.any { it < ' ' } }) return EditProblem.EVENT_FIELD_ONE_LINE
    if (!isValidDate(event.date)) return EditProblem.DATE_INVALID
    if (!isValidAge(event.age) || !isValidAge(event.husbandAge) || !isValidAge(event.wifeAge)) return EditProblem.AGE_INVALID
    if (!isValidUseIn(parseUseIn(event.useIn))) return EditProblem.USE_IN_INVALID
    return null
}

/** Empty, a date phrase in parentheses, or a date that GEDCOM (or [normalizedDate]) understands */
fun isValidDate(date: String): Boolean {
    val normalized = normalizedDate(date)
    if (normalized.isEmpty() || isDatePhrase(normalized)) return true
    return parseGedcomDate(normalized).date.hasDate
}

/** "(about the time of the flood)": a date in words, which GEDCOM keeps as it is */
fun isDatePhrase(date: String): Boolean = date.startsWith("(") && date.endsWith(")")

/** Empty, or an age that GEDCOM understands: 42y, 42y 3m, 6m 2d, CHILD */
fun isValidAge(age: String): Boolean = age.isBlank() || parseAge(age.trim()) != null

/**
 * A date that is understood but written otherwise than GEDCOM writes it ("abt 1850", the
 * "1771-1871" of other programs) as GEDCOM writes it; null when it is fine as it is, or not a date
 */
fun standardDate(date: String): String? {
    val normalized = normalizedDate(date)
    if (normalized.isEmpty() || isDatePhrase(normalized)) return null
    val standard = DateParts.of(normalized)?.takeIf { it.isValid }?.gedcom ?: return null
    return standard.takeIf { it != normalized }
}

private val NUMERIC_DATE = Regex("""^(\d{1,2})[-./](\d{1,2})[-./](\d{3,4})$""")
private val MONTHS = listOf("JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC")

/** "15-05-1995" (day first, as in the Netherlands) as GEDCOM writes it: "15 MAY 1995"; else trimmed as it is */
fun normalizedDate(date: String): String {
    val trimmed = date.trim().replace(Regex("\\s+"), " ")
    val match = NUMERIC_DATE.matchEntire(trimmed) ?: return trimmed
    val (day, month, year) = match.destructured
    val m = month.toInt()
    if (m !in 1..12 || day.toInt() !in 1..31) return trimmed
    return "${day.toInt()} ${MONTHS[m - 1]} $year"
}
