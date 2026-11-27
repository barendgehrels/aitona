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

/** Why the new relative cannot be added; null when they can (the service still checks the dates) */
fun relativeProblem(request: AddRelativeRequest): EditProblem? {
    val fields = listOf(request.given, request.surname, request.birthDate, request.birthPlace, request.deathDate, request.deathPlace)
    return when {
        request.given.isBlank() && request.surname.isBlank() -> EditProblem.RELATIVE_NO_NAME
        fields.any { it.trim().length > MAX_EVENT_FIELD_LENGTH } -> EditProblem.EVENT_FIELD_TOO_LONG
        !request.kind.choosesFamily && request.family != null -> EditProblem.RELATIVE_FAMILY
        else -> null
    }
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
