package org.barend.aitona.importer

import org.barend.aitona.gedcom.ExportRequest
import org.barend.aitona.gedcom.ExportScope
import org.barend.aitona.importer.Schema as S

/**
 * The rows an export takes, for [request]: everyone, or the branch around its person, with the
 * switches for notes, media and sources.
 *
 * The branch is the graph broken at the person, as the Delphi program did, but without a graph in
 * memory: two walks over the family links (see [branchOf]). Rows outside the branch are left out:
 * the individuals, the families, the pointers between them, and the notes, sources and objects
 * (the exporter writes those only when a row in the branch refers to them, see
 * [ExportOptions.referencedOnly]).
 */
fun exportedRows(request: ExportRequest, rowsOf: (Table) -> List<Row>): (Table) -> List<Row> {
    val branch = if (request.scope == ExportScope.EVERYONE) {
        null
    } else {
        branchOf(rowsOf(S.LINK_INDI_FAM), request.scope, requireNotNull(request.person) { "A branch needs a person" })
    }
    val individuals = branch?.individuals
    val families = branch?.families
    return { table ->
        val rows = rowsOf(table)
        when (table) {
            S.INDI -> rows.filter { it.isIn("id", individuals) }
            S.FAM -> rows.filter { it.isIn("id", families) }
            S.LINK_INDI_FAM -> rows.filter { it.isIn("indi_id", individuals) && it.isIn("fam_id", families) }
            // An association with a person outside the branch is left out, as its other person is not written
            S.ASSO -> rows.filter { it.isIn("indi_id", individuals) && it.isIn("indi_id_2", individuals) }
            S.NOTE -> if (request.notes) rows else emptyList()
            S.OBJE -> if (request.media) rows else emptyList()
            S.SOUR, S.REPO -> if (request.sources) rows else emptyList()
            else -> rows
        }
    }
}

/** The individuals and families of a branch */
class Branch(val individuals: Set<Int>, val families: Set<Int>)

/**
 * The branch around [person] in [scope]; [links] are the rows of link_INDI_FAM (roletype: spouse
 * or child). Both are walks over the family links:
 * - the ascendants: from a person, their parent families with all children (so the siblings),
 *   and on through both parents. Spouses of ancestors are left out, so a second spouse only comes
 *   in as the parent of someone in the branch;
 * - the descendants: from the person, their families (all their spouses and children), walking
 *   down through the children. Then, for every spouse of a descendant, the ascendants of that
 *   spouse, with the same walk as above. The person's own ancestors are not in it: that is the
 *   other half.
 */
internal fun branchOf(links: List<Row>, scope: ExportScope, person: Int): Branch {
    val familiesAsSpouse = HashMap<Int, MutableList<Int>>()
    val familiesAsChild = HashMap<Int, MutableList<Int>>()
    val spousesOf = HashMap<Int, MutableList<Int>>()
    val childrenOf = HashMap<Int, MutableList<Int>>()
    for (link in links) {
        val individual = link.number("indi_id") ?: continue
        val family = link.number("fam_id") ?: continue
        val role = link.number("roletype")
        if (role == S.ROLE_CHILD || role == S.ROLE_ADOPTED_CHILD) {
            familiesAsChild.getOrPut(individual) { mutableListOf() }.add(family)
            childrenOf.getOrPut(family) { mutableListOf() }.add(individual)
        } else {
            familiesAsSpouse.getOrPut(individual) { mutableListOf() }.add(family)
            spousesOf.getOrPut(family) { mutableListOf() }.add(individual)
        }
    }

    val individuals = mutableSetOf(person)
    val families = mutableSetOf<Int>()

    /** The ascendants of [start], with their parent families and the children in them */
    fun ascend(start: Int) {
        val queue = ArrayDeque(listOf(start))
        val reached = mutableSetOf(start)
        while (queue.isNotEmpty()) {
            val current = queue.removeFirst()
            for (family in familiesAsChild[current].orEmpty()) {
                families.add(family)
                individuals.addAll(childrenOf[family].orEmpty())
                for (parent in spousesOf[family].orEmpty()) {
                    individuals.add(parent)
                    if (reached.add(parent)) queue.add(parent)
                }
            }
        }
    }

    if (scope == ExportScope.ASCENDANTS) {
        ascend(person)
        return Branch(individuals, families)
    }

    // The descendants, and their families; the spouses are the other partners of those families
    val spouses = mutableSetOf<Int>()
    val queue = ArrayDeque(listOf(person))
    val reached = mutableSetOf(person)
    while (queue.isNotEmpty()) {
        val current = queue.removeFirst()
        for (family in familiesAsSpouse[current].orEmpty()) {
            families.add(family)
            for (partner in spousesOf[family].orEmpty()) {
                if (partner != current) spouses.add(partner)
                individuals.add(partner)
            }
            for (child in childrenOf[family].orEmpty()) {
                individuals.add(child)
                if (reached.add(child)) queue.add(child)
            }
        }
    }
    for (spouse in spouses) ascend(spouse)
    return Branch(individuals, families)
}

/** True when the row's [column] is in [ids]; every row when [ids] is null (everyone) */
private fun Row.isIn(column: String, ids: Set<Int>?): Boolean =
    ids == null || number(column)?.let { it in ids } == true

private fun Row.number(column: String): Int? = (get(column) as? Number)?.toInt()
