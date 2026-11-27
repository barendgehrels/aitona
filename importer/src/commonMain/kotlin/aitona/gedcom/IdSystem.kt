package aitona.gedcom

/**
 * Translates GEDCOM cross-reference ids (XREFs, e.g. `@I33@`) to numeric
 * database ids.
 *
 * If the XREF contains a number that is not yet in use, that number is used
 * as the id (`@I33@` becomes 33), so ids are recognizable. Otherwise the
 * maximum id so far plus one is used.
 *
 * [existingIds] are ids already present in the database (for importing into
 * an existing database); they are never handed out again.
 */
class IdSystem(existingIds: Collection<Int> = emptyList()) {
    private val existing: Set<Int> = existingIds.toHashSet()
    private val byXref = HashMap<String, Int>()
    private val newIds = HashSet<Int>()
    private var maxId: Int = existingIds.maxOrNull() ?: 0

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
        if (number != null && number >= 0 && !inUse(number)) {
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
