package org.barend.aitona.person

import org.barend.aitona.tree.RelationLink

/**
 * An image of the selected individual, shown large with the arrows to the people on it, as in the
 * Delphi version. In the Studio a click on the image places the arrow of [placing], and other
 * people can be added to the image (it is shared with them) or removed from it.
 */
data class ImageView(
    /** The individual whose details are shown */
    val individual: Int,
    /** The multimedia object */
    val media: Int,
    /** The names of the people on the image, by id, from the tree */
    val names: Map<Int, String> = emptyMap(),
    /** Whose arrow a click on the image places; null: none */
    val placing: Int? = null,
    /** The people found to add to the image; null when there is no search */
    val searchResults: List<RelationLink>? = null,
    val isSaving: Boolean = false,
    /** The crop of the individual's portrait while it is chosen (the Studio); null otherwise */
    val cropping: Crop? = null,
)

/** The numbers of the arrows, 1, 2, ..: the people with an arrow, in their order (left to right) */
fun arrowNumbers(people: List<MediaPerson>): Map<Int, Int> =
    people.filter { it.hasArrow }.withIndex().associate { (index, person) -> person.id to index + 1 }
