package org.barend.aitona.person

import kotlinx.serialization.Serializable

// Changing the events of an individual (the Studio, a user with EDIT), one at a time:
//   POST /person/event         with EventRequest: a new event (no id), or a change of one
//   POST /person/event/delete  with DeleteEventRequest
// The answer is the individual's new PersonResponse. An event belongs to the individual, or to
// one of the families in which they are husband or wife (a marriage).

const val PATH_PERSON_EVENT = "person/event"
const val PATH_PERSON_EVENT_DELETE = "person/event/delete"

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

/** The attributes, which have a value (OCCU organist); FACT and EVEN have a TYPE instead */
val ATTRIBUTE_CODES: Set<String> =
    setOf("CAST", "DSCR", "EDUC", "IDNO", "NATI", "NCHI", "NMR", "OCCU", "PROP", "RELI", "SSN", "TITL", "FACT")

/** EVEN and FACT say what they are in their TYPE */
fun needsType(code: String): Boolean = code == "EVEN" || code == "FACT"

/** What is wrong with an event; null when it can be saved. The date is checked by the service. */
fun eventProblem(event: EventEdit, isFamilyEvent: Boolean): EditProblem? {
    val codes = if (isFamilyEvent) FAMILY_EVENT_CODES else INDIVIDUAL_EVENT_CODES
    if (event.code !in codes) return EditProblem.UNKNOWN_EVENT_KIND
    if (needsType(event.code) && event.type.isBlank()) return EditProblem.EVENT_NEEDS_TYPE
    val fields = listOf(event.attribute, event.type, event.date, event.place, event.age, event.cause)
    if (fields.any { it.length > MAX_EVENT_FIELD_LENGTH }) return EditProblem.EVENT_FIELD_TOO_LONG
    if (fields.any { f -> f.any { it < ' ' } }) return EditProblem.EVENT_FIELD_ONE_LINE
    if (!isValidUseIn(parseUseIn(event.useIn))) return EditProblem.USE_IN_INVALID
    return null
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
