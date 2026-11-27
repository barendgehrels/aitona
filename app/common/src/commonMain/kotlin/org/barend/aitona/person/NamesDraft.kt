package org.barend.aitona.person

import org.barend.aitona.foundation.UiText

/**
 * One name in the editor. [key] identifies the row while names move, so each row keeps its text
 * fields; [id] is the stored name, null for a new one.
 */
data class DraftName(
    val key: Int,
    val id: Int?,
    val given: String = "",
    val surname: String = "",
    val suffix: String = "",
    /** The sources cited for the stored name: they go when it is removed */
    val citations: Int = 0,
) {
    val edit: NameEdit get() = NameEdit(id, given, surname, suffix)
}

/** The names of one individual while they are edited: changed, added, removed and moved, then saved at once */
data class NamesDraft(
    val individual: Int,
    val names: List<DraftName>,
    /** The names as they were: Save is only needed when they differ */
    private val original: List<NameEdit>,
    private val nextKey: Int,
    /** The sources of the stored names removed so far: saving removes them too */
    val removedCitations: Int = 0,
) {
    val edits: List<NameEdit> get() = names.map { it.edit }

    /** Null when the names can be saved */
    val problem: UiText? get() = namesProblem(edits)?.text()

    val isChanged: Boolean get() = edits.map { it.normalized() } != original.map { it.normalized() }

    /** The only name cannot go: an individual keeps one */
    val canRemove: Boolean get() = names.size > 1

    fun change(key: Int, given: String? = null, surname: String? = null, suffix: String? = null) = copy(
        names = names.map {
            if (it.key != key) it
            else it.copy(given = given ?: it.given, surname = surname ?: it.surname, suffix = suffix ?: it.suffix)
        },
    )

    /** A new, empty name at the end */
    fun add() = copy(names = names + DraftName(nextKey, id = null), nextKey = nextKey + 1)

    fun remove(key: Int): NamesDraft {
        val name = names.firstOrNull { it.key == key } ?: return this
        if (!canRemove) return this
        return copy(names = names - name, removedCitations = removedCitations + name.citations)
    }

    /** One place up (-1) or down (+1); the first name is the main name */
    fun move(key: Int, delta: Int): NamesDraft {
        val from = names.indexOfFirst { it.key == key }
        val to = from + delta
        if (from < 0 || to !in names.indices) return this
        val moved = names.toMutableList().apply { add(to, removeAt(from)) }
        return copy(names = moved)
    }

    fun request() = NamesRequest(individual, edits)

    companion object {
        /** The stored names of [person], in their order */
        fun of(person: PersonResponse): NamesDraft {
            val names = person.names.mapIndexed { index, name ->
                val parts = name.gedcom?.let(::nameParts)
                    ?: NameParts(name.given.orEmpty(), name.surname.orEmpty(), name.suffix.orEmpty())
                DraftName(index, name.id, parts.given, parts.surname, parts.suffix, name.citations)
            }
            return NamesDraft(person.id, names, names.map { it.edit }, names.size)
        }
    }
}

private fun NameEdit.normalized() = copy(given = given.trim(), surname = surname.trim(), suffix = suffix.trim())
