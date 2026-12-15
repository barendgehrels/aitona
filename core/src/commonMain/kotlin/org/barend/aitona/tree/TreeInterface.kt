package org.barend.aitona.tree

import kotlinx.serialization.Serializable
import org.barend.aitona.person.Crop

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
    /** Their portrait, when it has a display copy; null otherwise */
    val portrait: TreePortrait? = null,
    /** Where they are used, or not: "-family" leaves them out of the family chart (see UseIn.kt) */
    val useIn: String? = null,
    /** Their names checked for a chart (or more), instead of the main name */
    val names: List<TreeName> = emptyList(),
    /** Their other names (without slashes), for the search; the first one is [name] */
    val aliases: List<String> = emptyList(),
)

/** A name checked for [useIn], such as "fan": the name without slashes, and its surname */
@Serializable
data class TreeName(val name: String? = null, val surname: String? = null, val useIn: String? = null)

/** A portrait: the image (its display copy, by [sha256]) and the part of it; [crop] null for the whole image */
@Serializable
data class TreePortrait(val sha256: String, val crop: Crop? = null)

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
    /** The marriages (MARR) of the family, in the order of the GEDCOM file; empty without one */
    val marriages: List<TreeEvent> = emptyList(),
    /** The divorces (DIV) of the family, in the order of the GEDCOM file */
    val divorces: List<TreeEvent> = emptyList(),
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
