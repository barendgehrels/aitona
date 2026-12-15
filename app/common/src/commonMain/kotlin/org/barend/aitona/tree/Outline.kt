package org.barend.aitona.tree

/** What the tree shows: the descendants of all roots, or the ancestors of one individual. */
sealed interface TreeMode {
    data object Descendants : TreeMode
    data class Pedigree(val individualId: Int) : TreeMode
}

/**
 * One visible row of the tree.
 *
 * [key] identifies the row by its path from the root ("d/1/4/9"), because an individual can
 * appear more than once (intermarriage, or as root and as spouse).
 */
data class OutlineRow(
    val key: String,
    val depth: Int,
    /** Null for a group row, such as "Spouses" */
    val individualId: Int?,
    /** The node text of an individual; of a group row only the number, the screen adds the words */
    val text: String,
    val sex: String?,
    val adopted: Boolean,
    val expandable: Boolean,
    val expanded: Boolean,
)

private const val DESCENDANTS = "d"
private const val SPOUSES = "s"
private const val PEDIGREE = "p"
private const val LEFT_OUT = "x"

/** The group row of those left out of the tree, else the spouses */
val OutlineRow.isLeftOutGroup: Boolean get() = individualId == null && key == LEFT_OUT

/**
 * The visible rows of the tree in [mode]: the top level, and below every expanded row
 * (by [expanded] keys) its children. An individual is never shown below itself, so wrong data
 * (someone their own ancestor) cannot make the tree endless.
 */
fun outlineRows(genealogy: Genealogy, mode: TreeMode, expanded: Set<String>, nodeText: NodeText): List<OutlineRow> {
    val rows = mutableListOf<OutlineRow>()

    fun children(id: Int): List<TreeChild> = when (mode) {
        TreeMode.Descendants -> genealogy.children(id)
        is TreeMode.Pedigree -> genealogy.parents(id).map { TreeChild(it) }
    }

    fun addIndividual(key: String, depth: Int, child: TreeChild, path: Set<Int>) {
        val individual = genealogy[child.id] ?: return
        val below = children(child.id).filter { it.id !in path }
        val isExpanded = key in expanded && below.isNotEmpty()
        rows.add(
            OutlineRow(
                key = key,
                depth = depth,
                individualId = child.id,
                text = nodeText(individual, nodeText, if (nodeText == NodeText.DESCENDANTS) genealogy.descendantCount(child.id) else 0),
                sex = individual.sex,
                adopted = child.adopted,
                expandable = below.isNotEmpty(),
                expanded = isExpanded,
            ),
        )
        if (isExpanded) {
            for (c in below) addIndividual("$key/${c.id}", depth + 1, c, path + c.id)
        }
    }

    when (mode) {
        TreeMode.Descendants -> {
            for (root in genealogy.roots) addIndividual("$DESCENDANTS/$root", 0, TreeChild(root), setOf(root))
            val spouses = genealogy.spouses
            if (spouses.isNotEmpty()) {
                val isExpanded = SPOUSES in expanded
                rows.add(OutlineRow(SPOUSES, 0, null, "${spouses.size}", null, false, true, isExpanded))
                if (isExpanded) {
                    for (s in spouses) addIndividual("$SPOUSES/$s", 1, TreeChild(s), setOf(s))
                }
            }
            val leftOut = genealogy.leftOutOfTree
            if (leftOut.isNotEmpty()) {
                val isExpanded = LEFT_OUT in expanded
                rows.add(OutlineRow(LEFT_OUT, 0, null, "${leftOut.size}", null, false, true, isExpanded))
                if (isExpanded) {
                    for (s in leftOut) addIndividual("$LEFT_OUT/$s", 1, TreeChild(s), setOf(s))
                }
            }
        }
        is TreeMode.Pedigree -> {
            val id = mode.individualId
            addIndividual("$PEDIGREE/$id", 0, TreeChild(id), setOf(id))
        }
    }
    return rows
}

/** The key of the parent row, or null for a top-level row. */
fun parentKey(key: String): String? {
    val parts = key.split('/')
    return when {
        parts.size > 2 -> parts.dropLast(1).joinToString("/")
        parts.size == 2 && parts[0] == SPOUSES -> SPOUSES  // a spouse is below the group row
        parts.size == 2 && parts[0] == LEFT_OUT -> LEFT_OUT
        else -> null
    }
}

/** The key of the top-level row of [mode] for an individual. */
fun topKey(mode: TreeMode, individualId: Int): String = when (mode) {
    TreeMode.Descendants -> "$DESCENDANTS/$individualId"
    is TreeMode.Pedigree -> "$PEDIGREE/$individualId"
}

/**
 * The key of a row showing [individualId] in [mode], found from the bottom up (shortest path
 * first), or null if the individual is not in that tree. In the descendant tree it is below a
 * root, else below someone in the spouses group. Expanding all keys before it makes it visible.
 */
fun keyOf(genealogy: Genealogy, mode: TreeMode, individualId: Int): String? {
    if (genealogy[individualId] == null) return null
    return when (mode) {
        TreeMode.Descendants -> {
            val roots = genealogy.roots.toSet()
            val spouses = genealogy.spouses.toSet()
            val leftOut = genealogy.leftOutOfTree.toSet()
            // Up from the individual, to the nearest root; the nearest spouse if there is no root
            val below = mutableMapOf(individualId to individualId)   // ancestor to the one below it
            val todo = ArrayDeque(listOf(individualId))
            var spouse: Int? = null
            var left: Int? = null
            while (todo.isNotEmpty()) {
                val at = todo.removeFirst()
                if (at in roots) return pathKey(DESCENDANTS, at, below)
                if (spouse == null && at in spouses) spouse = at
                if (left == null && at in leftOut) left = at
                for (parent in genealogy.allParents(at)) {
                    if (parent !in below) {
                        below[parent] = at
                        todo.add(parent)
                    }
                }
            }
            spouse?.let { pathKey(SPOUSES, it, below) } ?: left?.let { pathKey(LEFT_OUT, it, below) }
        }
        is TreeMode.Pedigree -> {
            // Down from the individual whose ancestors are shown, along the parents the tree shows
            val top = mode.individualId
            val above = mutableMapOf(top to top)   // ancestor to the one above it in the tree
            val todo = ArrayDeque(listOf(top))
            while (todo.isNotEmpty()) {
                val at = todo.removeFirst()
                if (at == individualId) {
                    val path = generateSequence(at) { id -> above.getValue(id).takeIf { it != id } }.toList().reversed()
                    return "$PEDIGREE/" + path.joinToString("/")
                }
                for (parent in genealogy.parents(at)) {
                    if (parent !in above) {
                        above[parent] = at
                        todo.add(parent)
                    }
                }
            }
            null
        }
    }
}

/** "d/root/child/.../individual", following [below] down from [top] */
private fun pathKey(prefix: String, top: Int, below: Map<Int, Int>): String {
    val path = generateSequence(top) { id -> below.getValue(id).takeIf { it != id } }
    return "$prefix/" + path.joinToString("/")
}

/** The keys of the rows above [key], which must be expanded to show it: "d/1", "d/1/3" for "d/1/3/7" */
fun keysAbove(key: String): List<String> =
    generateSequence(parentKey(key)) { parentKey(it) }.toList().reversed()
