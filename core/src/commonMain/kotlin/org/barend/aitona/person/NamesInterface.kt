package org.barend.aitona.person

import kotlinx.serialization.Serializable

// Changing the names of an individual (the Studio, a user with EDIT):
//   POST /person/names  with NamesRequest; the answer is the new PersonResponse.
// The request holds all names, in their new order: the first is the main name. A name with an id
// keeps its row (and its sources and notes); one without is added; one left out is removed.

const val PATH_PERSON_NAMES = "person/names"

/** The longest given name, surname or suffix */
const val MAX_NAME_PART_LENGTH = 200

@Serializable
data class NamesRequest(val individual: Int, val names: List<NameEdit>)

/** One name as the editor gives it; [id] null for a new one */
@Serializable
data class NameEdit(
    val id: Int? = null,
    val given: String = "",
    val surname: String = "",
    /** What GEDCOM writes after the surname: "Sr", "(one of twins)" */
    val suffix: String = "",
)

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
    }
    return null
}
