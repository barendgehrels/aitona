package org.barend.aitona.person

import kotlinx.serialization.Serializable
import org.barend.aitona.tree.TreeFamily
import org.barend.aitona.tree.TreeIndividual

// Adding a new individual as a relative of the shown one (the Studio, a user with EDIT), as in
// the Delphi version:
//   POST /person/relative  with AddRelativeRequest; the answer is AddRelativeResponse
// - a father or mother: in the family in which the individual is a (natural) child; a new family
//   when there is none. Refused when that parent is known already.
// - a partner: in one of the individual's families that has no partner yet
//   ([AddRelativeRequest.family]: they become, say, the mother of its children), or in a new
//   family (family null).
// - a child: in one of the individual's families as husband or wife ([AddRelativeRequest.family]),
//   or in a new family without partner (family null). After the other children.
// - a brother or sister: in the family in which the individual is a (natural) child; a new family
//   without parents when there is none.

const val PATH_PERSON_RELATIVE = "person/relative"

@Serializable
enum class RelativeKind { FATHER, MOTHER, PARTNER, CHILD, SIBLING }

@Serializable
data class AddRelativeRequest(
    /** The individual whose details are shown */
    val individual: Int,
    val kind: RelativeKind,
    /**
     * For a child: the family (one in which the individual is husband or wife); for a partner: one
     * of those without partner. Null for a new family.
     */
    val family: Int? = null,
    val given: String = "",
    val surname: String = "",
    /** "M", "F" or "U"; a father is M and a mother F, whatever is given */
    val sex: String = "U",
    val birthDate: String = "",
    val birthPlace: String = "",
    val deathDate: String = "",
    val deathPlace: String = "",
)

@Serializable
data class AddRelativeResponse(
    /** The shown individual anew: their details, with the new relation */
    val person: PersonResponse,
    /** The new individual, as the tree index has them */
    val added: TreeIndividual,
    /** The family they were added to (new or changed), as the tree index has it */
    val family: TreeFamily,
)

/** Whether the new relative can go in one of the individual's own families */
val RelativeKind.choosesFamily: Boolean get() = this == RelativeKind.CHILD || this == RelativeKind.PARTNER

/** The sex of the new relative: given by the kind for a father and a mother */
fun relativeSex(kind: RelativeKind, sex: String): String = when (kind) {
    RelativeKind.FATHER -> "M"
    RelativeKind.MOTHER -> "F"
    else -> sex.takeIf { it == "M" || it == "F" } ?: "U"
}

/**
 * Why the new relative cannot be added; null when they can (the service still checks the dates).
 * The name follows the rules of the names editor, and the birth and death those of the events
 * editor, so that the relative can be edited afterward (and a '/' or a new line can't break the
 * stored name or the GEDCOM export).
 */
fun relativeProblem(request: AddRelativeRequest): EditProblem? {
    if (request.given.isBlank() && request.surname.isBlank()) return EditProblem.RELATIVE_NO_NAME
    if (!request.kind.choosesFamily && request.family != null) return EditProblem.RELATIVE_FAMILY
    namesProblem(listOf(NameEdit(given = request.given, surname = request.surname)))?.let { return it }
    val birth = EventEdit(code = "BIRT", date = request.birthDate.trim(), place = request.birthPlace.trim())
    val death = EventEdit(code = "DEAT", date = request.deathDate.trim(), place = request.deathPlace.trim())
    return eventProblem(birth, isFamilyEvent = false) ?: eventProblem(death, isFamilyEvent = false)
}

// Deleting an individual (the Studio, a user with EDIT):
//   POST /person/delete  with DeleteIndividualRequest; the answer is DeleteIndividualResponse
// First as a preview (what would go), then for real. With the individual go their names, events,
// notes, media links, citations, reference numbers, associations and family links; a note or
// object used elsewhere too stays. A family goes when at most one member is left and it has
// nothing of its own (no events, notes, sources, media), or when nobody is left at all.

const val PATH_PERSON_DELETE = "person/delete"

@Serializable
data class DeleteIndividualRequest(
    val individual: Int,
    /** Only tell what would go */
    val preview: Boolean = false,
)

@Serializable
data class DeleteIndividualResponse(
    val individual: Int,
    /** False for a preview */
    val deleted: Boolean,
    val names: Int = 0,
    val events: Int = 0,
    val notes: Int = 0,
    val media: Int = 0,
    /** The sources cited for the individual, their names and their events */
    val citations: Int = 0,
    /** The families that go with them */
    val removedFamilies: List<Int> = emptyList(),
    /** Their other families, as the tree index has them without the individual */
    val keptFamilies: List<TreeFamily> = emptyList(),
)

// Linking someone who is in the tree already as a relative of the shown individual, and the
// reverse (the Studio, a user with EDIT), as in the Delphi version:
//   POST /person/relative/link    with LinkRelativeRequest
//   POST /person/relative/unlink  with UnlinkRequest
//   POST /person/children/sort    with SortChildrenRequest
// The answer is FamiliesResponse. A link goes where adding a new relative of that kind goes, with
// one more choice for a father or mother: one of their families, in which the individual becomes
// a child. Refused when it is impossible: someone as their own ancestor, a second father, a child
// who has parents already (unlink first), or a link that exists already.
// Unlinking takes the individual out of one family without deleting anyone; the family goes as
// with a delete (at most one member left and nothing of its own).

const val PATH_PERSON_RELATIVE_LINK = "person/relative/link"
const val PATH_PERSON_RELATIVE_UNLINK = "person/relative/unlink"
const val PATH_PERSON_CHILDREN_SORT = "person/children/sort"

@Serializable
data class LinkRelativeRequest(
    /** The individual whose details are shown */
    val individual: Int,
    /** What [other] becomes of the individual */
    val kind: RelativeKind,
    /** Someone in the tree already */
    val other: Int,
    /**
     * For a child: one of the individual's families; for a partner: one of those without partner;
     * for a father or mother: one of the other's families, in which the individual becomes a child.
     * Null for the family as a new relative gets it.
     */
    val family: Int? = null,
)

/** The individual leaves [family]: as a child, or as a partner */
@Serializable
data class UnlinkRequest(val individual: Int, val family: Int)

/** The children of [family], one of the individual's own, by birth date; those without one last, in their order */
@Serializable
data class SortChildrenRequest(val individual: Int, val family: Int)

@Serializable
data class FamiliesResponse(
    /** The shown individual anew */
    val person: PersonResponse,
    /** The new and changed families, as the tree index has them */
    val families: List<TreeFamily> = emptyList(),
    /** The families that went */
    val removedFamilies: List<Int> = emptyList(),
)
