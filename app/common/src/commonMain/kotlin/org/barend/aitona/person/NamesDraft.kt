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
    /** GEDCOM NAME.TYPE: "maiden", a value of one's own, or empty */
    val type: String = "",
    /** Where it is the name shown: the charts checked for it, and words not known here (kept) */
    val useIn: List<String> = emptyList(),
    /** As stored */
    val storedUseIn: List<String> = emptyList(),
    /** Known to be wrong: kept, but not used for the tree and the charts */
    val wrong: Boolean = false,
    /** As stored */
    val storedWrong: Boolean = false,
) {
    /** The use only when it changed (empty clears it); else the service leaves it */
    val edit: NameEdit
        get() = NameEdit(
            id, given, surname, suffix, type, useIn = formatUseIn(useIn).orEmpty().takeIf { useIn.toSet() != storedUseIn.toSet() },
            wrong = wrong.takeIf { it != storedWrong },
        )
}

/** One user reference (REFN) in the editor; [key] identifies the row, [id] is the stored reference, null for a new one */
data class DraftRefn(val key: Int, val id: Int?, val value: String = "", val type: String = "") {
    val edit: RefnEdit get() = RefnEdit(id, value, type)
}

/**
 * The names of one individual while they are edited: changed, added, removed and moved, then saved
 * at once; with their user references (REFN), changed, added and removed.
 */
data class NamesDraft(
    val individual: Int,
    val names: List<DraftName>,
    /** The names as they were: Save is only needed when they differ */
    private val original: List<NameEdit>,
    private val nextKey: Int,
    /** The sources of the stored names removed so far: saving removes them too */
    val removedCitations: Int = 0,
    val refns: List<DraftRefn> = emptyList(),
    private val originalRefns: List<RefnEdit> = emptyList(),
    /** Where the individual is used, or left out ("-family"); words not known here are kept */
    val useIn: List<String> = emptyList(),
    private val originalUseIn: List<String> = emptyList(),
    /** The individual's own fields: sex, id, record numbers, restriction */
    val record: IndividualRecordEdit = IndividualRecordEdit(),
    private val originalRecord: IndividualRecordEdit = IndividualRecordEdit(),
) {
    val edits: List<NameEdit> get() = names.map { it.edit }

    val refnEdits: List<RefnEdit> get() = refns.map { it.edit }

    /** Null when the names and the references can be saved */
    val problem: UiText? get() = request().problem()?.text()

    private val areRefnsChanged: Boolean get() = refnEdits.map { it.normalized() } != originalRefns.map { it.normalized() }

    private val isUseInChanged: Boolean get() = useIn.toSet() != originalUseIn.toSet()

    private val isRecordChanged: Boolean get() = record.normalized() != originalRecord.normalized()

    val isChanged: Boolean get() = edits.map { it.normalized() } != original.map { it.normalized() } || areRefnsChanged || isUseInChanged ||
        isRecordChanged

    fun changeRecord(change: (IndividualRecordEdit) -> IndividualRecordEdit) = copy(record = change(record))

    /** The name [key] is the one [output] shows, or not: a chart shows one name, so the check moves from another */
    fun check(key: Int, output: String, checked: Boolean) = copy(
        names = names.map { name ->
            when {
                name.key == key -> name.copy(useIn = name.useIn.withUse(output, checked))
                checked -> name.copy(useIn = name.useIn.withUse(output, false))
                else -> name
            }
        },
    )

    /** Shown in [output], or left out of it */
    fun show(output: String, shown: Boolean) = copy(useIn = useIn.withLeftOut(output, !shown))

    fun changeRefn(key: Int, value: String? = null, type: String? = null) = copy(
        refns = refns.map { if (it.key != key) it else it.copy(value = value ?: it.value, type = type ?: it.type) },
    )

    /** A new, empty reference at the end */
    fun addRefn() = copy(refns = refns + DraftRefn(nextKey, id = null), nextKey = nextKey + 1)

    fun removeRefn(key: Int) = copy(refns = refns.filter { it.key != key })

    /** The only name cannot go: an individual keeps one */
    val canRemove: Boolean get() = names.size > 1

    fun change(key: Int, given: String? = null, surname: String? = null, suffix: String? = null, type: String? = null) = copy(
        names = names.map {
            if (it.key != key) it
            else it.copy(given = given ?: it.given, surname = surname ?: it.surname, suffix = suffix ?: it.suffix, type = type ?: it.type)
        },
    )

    /** The name with [key] marked as wrong, or not */
    fun markWrong(key: Int, wrong: Boolean) = copy(names = names.map { if (it.key == key) it.copy(wrong = wrong) else it })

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

    /** The references only when they changed: else the service leaves them as they are */
    fun request() = NamesRequest(
        individual, edits, refnEdits.takeIf { areRefnsChanged },
        useIn = useIn.takeIf { isUseInChanged }?.let { formatUseIn(it).orEmpty() },
        record = record.takeIf { isRecordChanged },
    )

    companion object {
        /** The stored names of [person], in their order */
        fun of(person: PersonResponse): NamesDraft {
            val names = person.names.mapIndexed { index, name ->
                val parts = name.gedcom?.let(::nameParts)
                    ?: NameParts(name.given.orEmpty(), name.surname.orEmpty(), name.suffix.orEmpty())
                DraftName(
                    index, name.id, parts.given, parts.surname, parts.suffix, name.citations, name.type.orEmpty(),
                    parseUseIn(name.useIn), parseUseIn(name.useIn), name.wrong, name.wrong,
                )
            }
            val refns = person.refns.mapIndexedNotNull { index, refn ->
                refn.id?.let { DraftRefn(names.size + index, it, refn.value.orEmpty(), refn.type.orEmpty()) }
            }
            val record = IndividualRecordEdit(
                sex = person.sex?.takeIf { it == "M" || it == "F" } ?: "U",
                xrefId = person.xrefId.orEmpty(), rin = person.rin.orEmpty(), rfn = person.rfn.orEmpty(),
                afn = person.afn.orEmpty(), resn = person.resn.orEmpty(),
            )
            return NamesDraft(
                person.id, names, names.map { it.edit }, names.size + person.refns.size,
                refns = refns, originalRefns = refns.map { it.edit },
                useIn = parseUseIn(person.useIn), originalUseIn = parseUseIn(person.useIn),
                record = record, originalRecord = record,
            )
        }
    }
}

private fun RefnEdit.normalized() = copy(value = value.trim(), type = type.trim())

private fun NameEdit.normalized() =
    copy(given = given.trim(), surname = surname.trim(), suffix = suffix.trim(), type = type.trim())

private fun IndividualRecordEdit.normalized() = IndividualRecordEdit(
    sex, normalizedXref(xrefId), rin.trim(), rfn.trim(), afn.trim(), resn.trim(),
)
