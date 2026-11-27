package org.barend.aitona.tree

/**
 * The family tree as the app uses it: individuals and their relations, built once from the
 * service's [TreeResponse].
 */
class Genealogy(private val response: TreeResponse) {
    val individuals: Map<Int, TreeIndividual> = response.individuals.associateBy { it.id }

    private val families: List<TreeFamily> = response.families

    /** The families in which an individual is husband or wife, in family order */
    private val partnerFamilies: Map<Int, List<TreeFamily>> = buildMap<Int, MutableList<TreeFamily>> {
        for (family in response.families) {
            for (partner in listOfNotNull(family.husband, family.wife).distinct()) {
                getOrPut(partner) { mutableListOf() }.add(family)
            }
        }
    }

    /** The families in which an individual is a child; the natural ones first */
    private val childFamilies: Map<Int, List<Pair<TreeFamily, Boolean>>> =
        buildMap<Int, MutableList<Pair<TreeFamily, Boolean>>> {
            for (family in response.families) {
                for (child in family.children) getOrPut(child.id) { mutableListOf() }.add(family to child.adopted)
            }
        }.mapValues { (_, families) -> families.sortedBy { (_, adopted) -> adopted } }

    operator fun get(id: Int): TreeIndividual? = individuals[id]

    /** The same tree, with another birth and death for [id] (after an edit) */
    fun withLifetime(id: Int, birth: TreeEvent?, death: TreeEvent?): Genealogy = Genealogy(
        response.copy(individuals = response.individuals.map { if (it.id == id) it.copy(birth = birth, death = death) else it }),
    )

    /** The same tree, with another main name for [id] (after an edit) */
    fun renamed(id: Int, name: String?, surname: String?): Genealogy = Genealogy(
        response.copy(individuals = response.individuals.map { if (it.id == id) it.copy(name = name, surname = surname) else it }),
    )

    /** The same tree, with a new individual and a new or changed family (after adding a relative) */
    fun withRelative(added: TreeIndividual, family: TreeFamily): Genealogy = Genealogy(
        response.copy(
            individuals = response.individuals.filter { it.id != added.id } + added,
            families = if (response.families.any { it.id == family.id }) response.families.map { if (it.id == family.id) family else it }
            else response.families + family,
        ),
    )

    /** The same tree without [id], without the [removed] families, and with the [kept] ones as they are now */
    fun withoutIndividual(id: Int, removed: List<Int>, kept: List<TreeFamily>): Genealogy {
        val keptById = kept.associateBy { it.id }
        return Genealogy(
            response.copy(
                individuals = response.individuals.filter { it.id != id },
                families = response.families.filter { it.id !in removed }.map { keptById[it.id] ?: it },
            ),
        )
    }

    fun family(id: Int): TreeFamily? = families.firstOrNull { it.id == id }

    /** The first family in which [id] is a natural child, as the service takes it for a new parent or sibling */
    fun birthFamily(id: Int): TreeFamily? =
        childFamilies[id]?.filter { (_, adopted) -> !adopted }?.minByOrNull { (f, _) -> f.id }?.first

    fun hasParents(id: Int): Boolean = parents(id).isNotEmpty()

    /** Father and mother, from the first (natural) family in which the individual is a child */
    fun parents(id: Int): List<Int> {
        val (family, _) = childFamilies[id]?.firstOrNull { (f, _) -> f.husband != null || f.wife != null }
            ?: return emptyList()
        return listOfNotNull(family.husband, family.wife).filter { it in individuals }
    }

    /** Husbands and wives, in family order */
    fun partners(id: Int): List<Int> =
        partnerFamilies[id].orEmpty()
            .mapNotNull { f -> if (f.husband == id) f.wife else f.husband }
            .filter { it in individuals }
            .distinct()

    /**
     * The children over all families, in family order. A child in two families of the same
     * parent (such as born in one, adopted in the other) appears once; adopted only if it is
     * adopted in every family.
     */
    fun children(id: Int): List<TreeChild> {
        val all = partnerFamilies[id].orEmpty().flatMap { it.children }.filter { it.id in individuals }
        return all.map { it.id }.distinct().map { childId ->
            TreeChild(childId, adopted = all.filter { it.id == childId }.all { it.adopted })
        }
    }

    /** The children of a family, in order */
    fun childrenOf(familyId: Int): List<Int> =
        families.firstOrNull { it.id == familyId }?.children.orEmpty().map { it.id }.filter { it in individuals }

    /** The ids of the families in which [id] is husband or wife */
    fun partnerFamilyIds(id: Int): List<Int> = partnerFamilies[id].orEmpty().map { it.id }

    /** The partner in [familyId] of [id], if any */
    fun partnerIn(familyId: Int, id: Int): Int? =
        partnerFamilies[id].orEmpty().firstOrNull { it.id == familyId }
            ?.let { f -> if (f.husband == id) f.wife else f.husband }
            ?.takeIf { it in individuals }

    /** Father and mother of every family in which [id] is a child (natural ones first), for finding paths */
    internal fun allParents(id: Int): List<Int> =
        childFamilies[id].orEmpty().flatMap { (f, _) -> listOfNotNull(f.husband, f.wife) }
            .filter { it in individuals }.distinct()

    /**
     * The number of distinct descendants (children, adopted ones too, and their descendants), and
     * how many of them are male. Someone who descends in two ways (intermarriage) counts once.
     */
    fun descendantCount(id: Int): Int = descendants(id).count

    private class Descendants(val count: Int, val males: Int)

    private val descendantCache = mutableMapOf<Int, Descendants>()

    private fun descendants(id: Int): Descendants = descendantCache.getOrPut(id) {
        val seen = mutableSetOf(id)
        val todo = ArrayDeque(listOf(id))
        var males = 0
        while (todo.isNotEmpty()) {
            for (child in children(todo.removeFirst())) {
                if (seen.add(child.id)) {
                    todo.add(child.id)
                    if (individuals[child.id]?.sex == "M") males++
                }
            }
        }
        Descendants(seen.size - 1, males)
    }

    /**
     * The connected group (family tree) of every individual: everyone linked to each other by
     * families, as husband, wife or child. Union-find, with the smallest id as the group's id.
     */
    private val groups: Map<Int, Int> by lazy {
        val parent = individuals.keys.associateWith { it }.toMutableMap()
        fun find(id: Int): Int {
            var root = id
            while (parent.getValue(root) != root) root = parent.getValue(root)
            var at = id
            while (at != root) at = parent.put(at, root)!!
            return root
        }
        for (family in families) {
            val members = (listOfNotNull(family.husband, family.wife) + family.children.map { it.id })
                .filter { it in individuals }
            for (member in members.drop(1)) {
                val a = find(members.first())
                val b = find(member)
                if (a != b) parent[maxOf(a, b)] = minOf(a, b)
            }
        }
        individuals.keys.associateWith { find(it) }
    }

    /**
     * The roots of the descendant tree, after the Delphi version: of every connected group, the
     * individual without parents with the most descendants (male descendants and then being male
     * decide a tie). Sorted by number of descendants (most first), then by surname and name.
     */
    val roots: List<Int> by lazy {
        val rank = compareBy<Int>(
            { descendants(it).count },
            { descendants(it).males },
            { if (individuals[it]?.sex == "M") 1 else 0 },
            { -it },
        )
        individuals.keys.filter { !hasParents(it) }
            .groupBy { groups.getValue(it) }
            .values.map { candidates -> candidates.maxWith(rank) }
            .sortedWith(compareByDescending<Int> { descendants(it).count }.then(byName))
    }

    /**
     * Everyone else without parents, shown apart under "Spouses": married into the tree, or the
     * ancestor of a smaller branch. Sorted by surname and name.
     */
    val spouses: List<Int> by lazy {
        val rootSet = roots.toSet()
        individuals.keys.filter { it !in rootSet && !hasParents(it) }.sortedWith(byName)
    }

    private val byName: Comparator<Int> = compareBy<Int>(
        { individuals[it]?.surname.orEmpty().lowercase() },
        { individuals[it]?.name.orEmpty().lowercase() },
        { it },
    )
}
