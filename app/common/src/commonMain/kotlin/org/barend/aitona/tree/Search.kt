package org.barend.aitona.tree

/** At most this many results: a search that finds more says too little */
const val MAX_SEARCH_RESULTS = 200

/**
 * Searches the tree, after the simple search of the Delphi version: a number is an id, and also
 * a year of birth or death; text matches names, every word somewhere in the name (case ignored).
 * Sorted by surname and name.
 */
fun search(genealogy: Genealogy, query: String): List<Int> {
    val words = query.trim().lowercase().split(Regex("\\s+")).filter { it.isNotEmpty() }
    if (words.isEmpty()) return emptyList()
    val number = words.singleOrNull()?.toIntOrNull()
    val found = genealogy.individuals.values.filter { individual ->
        if (number != null) {
            individual.id == number ||
                sortDateYear(individual.birth?.sortDate) == number ||
                sortDateYear(individual.death?.sortDate) == number
        } else {
            val name = individual.name.orEmpty().lowercase()
            words.all { it in name }
        }
    }
    val byName = compareBy<TreeIndividual>(
        { if (it.id == number) 0 else 1 },   // the id first
        { it.surname.orEmpty().lowercase() },
        { it.name.orEmpty().lowercase() },
        { it.id },
    )
    return found.sortedWith(byName).take(MAX_SEARCH_RESULTS).map { it.id }
}
