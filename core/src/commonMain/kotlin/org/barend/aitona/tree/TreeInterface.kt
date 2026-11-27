package org.barend.aitona.tree

import kotlinx.serialization.Serializable

/**
 * The answer of POST /tree (no request body): the index of the whole family tree, enough to build
 * the tree view (descendants, pedigree, spouses) and its node texts. Details per individual
 * are loaded separately.
 */
@Serializable
data class TreeResponse(
    val individuals: List<TreeIndividual>,
    val families: List<TreeFamily>,
)

@Serializable
data class TreeIndividual(
    val id: Int,
    /** The first name (by sequence) without slashes: "Johann Sebastian Bach" */
    val name: String? = null,
    val surname: String? = null,
    /** "M", "F", "U", or null */
    val sex: String? = null,
    val birth: TreeEvent? = null,
    val death: TreeEvent? = null,
)

/** A birth or death: the GEDCOM date as written, its sort date (see sortDateYear), and the place. */
@Serializable
data class TreeEvent(
    val date: String? = null,
    val sortDate: String? = null,
    val place: String? = null,
)

@Serializable
data class TreeFamily(
    val id: Int,
    val husband: Int? = null,
    val wife: Int? = null,
    /** In the order of the GEDCOM file */
    val children: List<TreeChild> = emptyList(),
)

@Serializable
data class TreeChild(val id: Int, val adopted: Boolean = false)

/**
 * The year of a sort date such as "18221002e" (exact), "18280000a" (before 1828); null for a date
 * before Christ, an order without a date (such as "Z001"), or year 0.
 */
fun sortDateYear(sortDate: String?): Int? {
    if (sortDate == null || sortDate.length < 4) return null
    val year = sortDate.substring(0, 4).takeIf { s -> s.all { it.isDigit() } }?.toInt() ?: return null
    return year.takeIf { it > 0 }
}
