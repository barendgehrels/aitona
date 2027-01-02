package org.barend.aitona.tree

import org.barend.aitona.person.displayName
import org.barend.aitona.foundation.displayedDate

/** What a node of the tree shows, after the node formatters of the Delphi version. */
enum class NodeText {
    NAME,
    LIFETIME,
    AGE,
    BIRTH,
    DEATH,
    DESCENDANTS,
    ID,
}

internal const val UNKNOWN_NAME = "?"

/** The text of an individual's node; [descendants] is needed for [NodeText.DESCENDANTS] only. */
fun nodeText(individual: TreeIndividual, nodeText: NodeText, descendants: Int = 0): String {
    val name = individual.name?.takeIf { it.isNotBlank() }?.let(::displayName) ?: UNKNOWN_NAME
    val birthYear = sortDateYear(individual.birth?.sortDate)
    val deathYear = sortDateYear(individual.death?.sortDate)
    return when (nodeText) {
        NodeText.NAME -> name
        NodeText.LIFETIME ->
            if (birthYear == null && deathYear == null) name
            else "$name (${birthYear ?: ""}–${deathYear ?: ""})"
        NodeText.AGE ->
            if (birthYear != null && deathYear != null && deathYear >= birthYear) "$name (${deathYear - birthYear})"
            else name
        NodeText.BIRTH -> withEvent(name, "*", individual.birth)
        NodeText.DEATH -> withEvent(name, "†", individual.death)
        NodeText.DESCENDANTS -> if (descendants > 0) "$name ($descendants)" else name
        NodeText.ID -> "$name [${individual.id}]"
    }
}

private fun withEvent(name: String, sign: String, event: TreeEvent?): String {
    val parts = listOfNotNull(event?.date?.takeIf { it.isNotBlank() }?.let(::displayedDate), event?.place?.takeIf { it.isNotBlank() })
    return if (parts.isEmpty()) name else "$name, $sign ${parts.joinToString(", ")}"
}
