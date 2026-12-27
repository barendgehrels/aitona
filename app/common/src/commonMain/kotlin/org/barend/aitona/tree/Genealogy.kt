package org.barend.aitona.tree

import org.barend.aitona.person.PersonResponse
import org.barend.aitona.person.displayName
import org.barend.aitona.person.USE_TREE
import org.barend.aitona.person.isLeftOutOf
import org.barend.aitona.person.isUsedIn
import org.barend.aitona.person.parseUseIn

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

    /**
     * The same tree with the marriages and divorces of the families in which [person] is a
     * partner, as their events are in [person] now (after an edit of an event)
     */
    fun withFamilyEventsOf(person: PersonResponse): Genealogy {
        val changed = partnerFamilyIds(person.id).mapNotNull { id ->
            family(id)?.let { family ->
                family.copy(
                    marriages = familyEventsOf(person, id, "MARR"),
                    divorces = familyEventsOf(person, id, "DIV"),
                )
            }
        }
        return withFamilies(changed)
    }

    private fun familyEventsOf(person: PersonResponse, family: Int, code: String): List<TreeEvent> =
        person.events.filter { it.family == family && it.code == code && !it.wrong }
            .map { TreeEvent(it.date, it.sortDate, it.place) }

    /** The same tree, with another sex for [id] (after an edit) */
    fun withSex(id: Int, sex: String?): Genealogy =
        if (this[id]?.sex == sex) this
        else Genealogy(response.copy(individuals = response.individuals.map { if (it.id == id) it.copy(sex = sex) else it }))

    /** The same tree, with another portrait for [id] (after an edit) */
    fun withPortrait(id: Int, portrait: TreePortrait?): Genealogy =
        if (this[id]?.portrait == portrait) this
        else Genealogy(response.copy(individuals = response.individuals.map { if (it.id == id) it.copy(portrait = portrait) else it }))

    /** The same tree, with another main name for [id], and where they and their names are used (after an edit) */
    fun renamed(id: Int, name: String?, surname: String?, useIn: String? = this[id]?.useIn, names: List<TreeName> = this[id]?.names.orEmpty()): Genealogy =
        Genealogy(
            response.copy(
                individuals = response.individuals.map {
                    if (it.id == id) it.copy(name = name, surname = surname, useIn = useIn, names = names) else it
                },
            ),
        )

    /**
     * The tree as [output] (such as the family chart) shows it: everyone by the name checked for
     * it, else the main name, and without those left out of it ("-family"), except [rootId].
     * Their relatives stay: the children of a left-out partner hang from the other parent.
     */
    fun shownIn(output: String, rootId: Int): Genealogy {
        if (response.individuals.none { it.useIn != null || it.names.isNotEmpty() }) return this
        val shown = response.individuals.mapNotNull { individual ->
            if (individual.id != rootId && parseUseIn(individual.useIn).isLeftOutOf(output)) return@mapNotNull null
            val checked = individual.names.firstOrNull { parseUseIn(it.useIn).isUsedIn(output) }
            if (checked == null) individual else individual.copy(name = checked.name, surname = checked.surname)
        }
        return Genealogy(response.copy(individuals = shown))
    }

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

    /** The same tree with the [changed] families (new ones added) and without the [removed] ones (after linking or unlinking) */
    fun withFamilies(changed: List<TreeFamily>, removed: List<Int> = emptyList()): Genealogy {
        val byId = changed.associateBy { it.id }
        val known = response.families.map { it.id }.toSet()
        return Genealogy(
            response.copy(
                families = response.families.filter { it.id !in removed }.map { byId[it.id] ?: it } +
                    changed.filter { it.id !in known && it.id !in removed },
            ),
        )
    }

    /** The ids of the families in which [id] is a child, the natural ones first */
    fun childFamilyIds(id: Int): List<Int> = childFamilies[id].orEmpty().map { (f, _) -> f.id }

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
     * The children over all families, by birth date (those without one last, in family order),
     * as the child panel shows them. A child in two families of the same parent (such as born
     * in one, adopted in the other) appears once; adopted only if it is adopted in every family.
     */
    fun children(id: Int): List<TreeChild> {
        val all = partnerFamilies[id].orEmpty().flatMap { it.children }.filter { it.id in individuals }
        val children = all.map { it.id }.distinct().map { childId ->
            TreeChild(childId, adopted = all.filter { it.id == childId }.all { it.adopted })
        }
        return children.byDate { individuals[it.id]?.birth?.sortDate }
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
    val roots: List<Int> by lazy { allRoots.filter { !isLeftOutOfTree(it) } }

    private val allRoots: List<Int> by lazy {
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
    val spouses: List<Int> by lazy { allSpouses.filter { !isLeftOutOfTree(it) } }

    private val allSpouses: List<Int> by lazy {
        val rootSet = allRoots.toSet()
        individuals.keys.filter { it !in rootSet && !hasParents(it) }.sortedWith(byName)
    }

    /**
     * The roots and spouses left out of the tree ("-tree": someone not linked, not sure of), in a
     * group of their own at the end. Sorted by surname and name.
     */
    val leftOutOfTree: List<Int> by lazy { (allRoots + allSpouses).filter { isLeftOutOfTree(it) }.sortedWith(byName) }

    private fun isLeftOutOfTree(id: Int): Boolean = parseUseIn(individuals[id]?.useIn).isLeftOutOf(USE_TREE)

    private val byName: Comparator<Int> = compareBy<Int>(
        { displayName(individuals[it]?.surname.orEmpty()).lowercase() },
        { displayName(individuals[it]?.name.orEmpty()).lowercase() },
        { it },
    )
}
