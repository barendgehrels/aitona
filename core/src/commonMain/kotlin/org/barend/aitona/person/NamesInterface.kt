package org.barend.aitona.person

import kotlinx.serialization.Serializable

// Changing the names of an individual (the Studio, a user with EDIT):
//   POST /person/names  with NamesRequest; the answer is the new PersonResponse.
// The request holds all names, in their new order: the first is the main name. A name with an id
// keeps its row (and its sources and notes); one without is added; one left out is removed.
// The user references (REFN) go the same way, when the request holds them.

const val PATH_PERSON_NAMES = "person/names"

/** The longest given name, surname or suffix */
const val MAX_NAME_PART_LENGTH = 200

@Serializable
data class NamesRequest(
    val individual: Int,
    val names: List<NameEdit>,
    /** All user references (REFN) in their order; null leaves them as they are */
    val refns: List<RefnEdit>? = null,
    /** Of the individual: "-family" leaves them out of the family chart (see UseIn.kt); null leaves it as it is, empty clears it */
    val useIn: String? = null,
)

/** One user reference (GEDCOM REFN with its TYPE) as the editor gives it; [id] null for a new one */
@Serializable
data class RefnEdit(
    val id: Int? = null,
    /** The reference itself, such as "B205" */
    val value: String = "",
    /** Whose reference it is, such as "ken1970"; may be empty */
    val type: String = "",
)

/** The longest reference or reference type */
const val MAX_REFN_LENGTH = 100

/** One name as the editor gives it; [id] null for a new one */
@Serializable
data class NameEdit(
    val id: Int? = null,
    val given: String = "",
    val surname: String = "",
    /** What GEDCOM writes after the surname: "Sr", "(one of twins)" */
    val suffix: String = "",
    /** GEDCOM NAME.TYPE: one of [NAME_TYPES], a value of one's own, or empty */
    val type: String = "",
    /** The charts (and later more) that show this name instead of the main name: "fan, family" (see UseIn.kt); null leaves it as it is, empty clears it */
    val useIn: String? = null,
)

/** The name types of GEDCOM 5.5.1 (NAME.TYPE); any other value is allowed too */
val NAME_TYPES: List<String> = listOf("birth", "aka", "immigrant", "maiden", "married")

/** The longest name type */
const val MAX_NAME_TYPE_LENGTH = 50

/** A GEDCOM name in its parts: given names, the surname between the slashes, and what follows */
data class NameParts(val given: String, val surname: String, val suffix: String)

/** "Johann Sebastian /Bach/ Sr" in its parts; without slashes, all is given name */
fun nameParts(gedcom: String): NameParts {
    val first = gedcom.indexOf('/')
    if (first < 0) return NameParts(gedcom.trim(), "", "")
    val second = gedcom.indexOf('/', first + 1)
    if (second < 0) return NameParts(gedcom.substring(0, first).trim(), gedcom.substring(first + 1).trim(), "")
    return NameParts(
        gedcom.substring(0, first).trim(),
        gedcom.substring(first + 1, second).trim(),
        gedcom.substring(second + 1).trim(),
    )
}

/** The parts of an edit, trimmed */
fun NameEdit.parts(): NameParts = NameParts(given.trim(), surname.trim(), suffix.trim())

/** As GEDCOM writes it, always with the slashes: "John //" for a name without surname */
fun NameParts.gedcom(): String = listOf(given, "/$surname/", suffix).filter { it.isNotEmpty() }.joinToString(" ")

/** Without slashes, as the tree and the search show it: "Johann Sebastian Bach Sr" */
fun NameParts.plain(): String = listOf(given, surname, suffix).filter { it.isNotEmpty() }.joinToString(" ")

/**
 * A name as it is shown: an underscore joins the words of one name ("Mary_Ann", "van_Beethoven"),
 * so that a chart that shortens names by word keeps them together. Stored and edited with the
 * underscore; shown with a space.
 */
fun displayName(name: String): String = name.replace('_', ' ')

/** What is wrong with the names of a request; null when they can be saved */
fun namesProblem(names: List<NameEdit>): EditProblem? {
    if (names.isEmpty()) return EditProblem.NO_NAMES
    val ids = names.mapNotNull { it.id }
    if (ids.size != ids.toSet().size) return EditProblem.NAME_TWICE
    for (name in names) {
        val parts = name.parts()
        val all = listOf(parts.given, parts.surname, parts.suffix)
        if (parts.given.isEmpty() && parts.surname.isEmpty()) return EditProblem.NAME_EMPTY
        if (all.any { '/' in it }) return EditProblem.NAME_SLASH
        if (all.any { c -> c.any { it < ' ' } }) return EditProblem.NAME_ONE_LINE
        if (all.any { it.length > MAX_NAME_PART_LENGTH }) return EditProblem.NAME_TOO_LONG
        val type = name.type.trim()
        if (type.any { it < ' ' } || type.length > MAX_NAME_TYPE_LENGTH) return EditProblem.NAME_TYPE_INVALID
        if (!isValidUseIn(parseUseIn(name.useIn))) return EditProblem.USE_IN_INVALID
    }
    // A chart shows one name: checked for it on one name at most
    val checked = names.flatMap { name -> parseUseIn(name.useIn).filter { !it.startsWith("-") } }
    if (checked.size != checked.toSet().size) return EditProblem.NAME_USE_TWICE
    return null
}

/** What is wrong with the user references of a request; null when they can be saved */
fun refnsProblem(refns: List<RefnEdit>): EditProblem? {
    val ids = refns.mapNotNull { it.id }
    if (ids.size != ids.toSet().size) return EditProblem.REFN_TWICE
    for (refn in refns) {
        val value = refn.value.trim()
        val type = refn.type.trim()
        if (value.isEmpty()) return EditProblem.REFN_EMPTY
        if (listOf(value, type).any { part -> part.length > MAX_REFN_LENGTH || part.any { it < ' ' } }) return EditProblem.REFN_INVALID
    }
    return null
}

/** What is wrong with a request: its names first, then its user references */
fun NamesRequest.problem(): EditProblem? =
    namesProblem(names) ?: refns?.let(::refnsProblem) ?: EditProblem.USE_IN_INVALID.takeIf { !isValidUseIn(parseUseIn(useIn)) }
