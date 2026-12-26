package org.barend.aitona.importer

/**
 * Translates GEDCOM cross-reference ids (XREFs, e.g. `@I33@`) to numeric
 * database ids.
 *
 * If the XREF contains a number that is not yet in use, that number is used
 * as the id (`@I33@` becomes 33), so ids are recognizable. Otherwise the
 * maximum id so far plus one is used.
 *
 * [existingIds] are ids already present in the database (for importing into
 * an existing database); they are never handed out again. [existingXrefs]: the XREFs of those
 * records, which keep referring to them. With [numbersFromXrefs] false (additions), new records
 * always get the next id, never the number in their XREF: the XREFs of an additions file mean
 * nothing in the database. [sequence]: the highest id ever handed out (also of rows deleted
 * since); a new id is higher.
 */
class IdSystem(
    existingIds: Collection<Int> = emptyList(),
    private val existingXrefs: Map<String, Int> = emptyMap(),
    private val numbersFromXrefs: Boolean = true,
    sequence: Int = 0,
) {
    private val existing: Set<Int> = existingIds.toHashSet() + existingXrefs.values
    private val byXref = HashMap<String, Int>(existingXrefs)
    private val newIds = HashSet<Int>()
    private var maxId: Int = maxOf(existing.maxOrNull() ?: 0, sequence)
    private val defined = HashSet<String>()

    /** Whether [xref] is a record of the database imported into. */
    fun isExisting(xref: String): Boolean = xref in existingXrefs

    /** Marks [xref] as defined by a record of the file. */
    fun define(xref: String) {
        if (xref.isNotEmpty()) defined.add(xref)
    }

    /** The XREFs referred to, but neither defined in the file nor existing in the database. */
    fun undefinedXrefs(): List<String> = byXref.keys.filter { it !in defined && it !in existingXrefs }.sorted()

    /** The ids of [undefinedXrefs] */
    fun undefinedIds(): List<Int> = undefinedXrefs().map { byXref.getValue(it) }

    private fun add(id: Int, xref: String) {
        if (xref.isNotEmpty()) byXref[xref] = id
        newIds.add(id)
        if (id > maxId) maxId = id
    }

    private fun addNext(xref: String): Int = (maxId + 1).also { add(it, xref) }

    /** A new id, not related to an XREF (for inline notes, sources, objects). */
    fun newId(): Int = addNext("")

    private fun inUse(id: Int) = id <= maxId && (id in existing || id in newIds)

    /**
     * The id for [xref]: the same id as before if it was seen already
     * (references may come before the definition), else a new one.
     * With [check] false, an earlier occurrence is not looked up (used for
     * individuals as long as nothing referred to them).
     */
    fun getId(xref: String, check: Boolean = true): Int {
        if (check) byXref[xref]?.let { return it }

        // Change e.g. @I33@ to 33, and @ND12341234@ to 12341234
        val number = extractNumber(xref).toIntOrNull()
        if (numbersFromXrefs && number != null && number >= 0 && !inUse(number)) {
            add(number, xref)
            return number
        }
        return addNext(xref)
    }

    private fun extractNumber(xref: String): String {
        var start = 0
        while (start < xref.length - 1 && !xref[start].isDigit()) start++
        return xref.substring(start, maxOf(start, xref.length - 1)) // without trailing @
    }
}
