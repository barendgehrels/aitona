package org.barend.aitona.importer

import org.barend.aitona.importer.Schema as S

/**
 * What an additions import needs to know of the database it adds to: the ids and XREFs of the
 * records (an XREF of the database in the file refers to that record), the highest ids of the
 * other records, the sequence numbers so far, the family links, and the marks of earlier imports.
 *
 * Read with [QUERIES], plain SQL, so the CLI (JDBC) and the service (D1) read it alike:
 * [fromResults] takes their rows in the same order.
 */
class BaseDatabase(
    /** INDI, FAM, SOUR, NOTE, OBJE and REPO: id to XREF (empty for a record without one) */
    val records: Map<Table, Map<Int, String>>,
    /** The highest id of the tables whose ids the importer counts itself */
    val maxIds: Map<Table, Int>,
    /** The rows of link_INDI_FAM: family id, individual id, role, seq */
    val familyLinks: List<FamilyLink>,
    /** The highest name seq per individual */
    val nameSeq: Map<Int, Int>,
    /** The mark_tag of every import so far */
    val marks: Set<String>,
    /** The highest id ever handed out per table (sqlite_sequence), also of rows deleted since */
    val sequences: Map<String, Int> = emptyMap(),
) {
    class FamilyLink(val famId: Int, val indiId: Int, val role: Int, val seq: Int)

    fun xrefs(table: Table): Map<String, Int> =
        records[table].orEmpty().entries.filter { it.value.isNotEmpty() }.associate { it.value to it.key }

    fun ids(table: Table): Set<Int> = records[table].orEmpty().keys

    /** The highest id ever handed out in [table]: a new row gets a higher one */
    fun sequence(table: Table): Int = sequences[table.name] ?: 0

    companion object {
        val RECORD_TABLES = listOf(S.INDI, S.FAM, S.SOUR, S.NOTE, S.OBJE, S.REPO)

        /** Tables whose ids the importer hands out with a counter (GedcomImporter.*Id) */
        val COUNTED_TABLES = listOf(S.EVEN, S.NAME, S.CIT, S.RCIT, S.REFN, S.ADDR, S.ASSO, S.OTHER, S.LINK_INDI_FAM)

        private val MARKED_TABLES = listOf(S.INDI, S.FAM, S.EVEN, S.NAME, S.NOTE, S.SOUR)

        // One query per table: D1 allows only a few terms in a compound SELECT (UNION)
        val QUERIES: List<String> = RECORD_TABLES.map { "SELECT id, xref_id FROM ${it.name}" } +
            COUNTED_TABLES.map { "SELECT MAX(id) FROM ${it.name}" } +
            listOf(
                "SELECT fam_id, indi_id, roletype, seq FROM ${S.LINK_INDI_FAM.name}",
                "SELECT indi_id, MAX(seq) FROM ${S.NAME.name} GROUP BY indi_id",
            ) +
            MARKED_TABLES.map { "SELECT DISTINCT $COLUMN_MARK_TAG FROM ${it.name}" } +
            listOf("SELECT name, seq FROM sqlite_sequence")

        /** From the rows of [QUERIES], in their order; a row is a list of its column values. */
        fun fromResults(results: List<List<List<Any?>>>): BaseDatabase {
            require(results.size == QUERIES.size) { "Expected ${QUERIES.size} results, got ${results.size}" }
            fun int(value: Any?): Int = (value as? Number)?.toInt() ?: 0
            val records = RECORD_TABLES.withIndex().associate { (i, table) ->
                table to results[i].associate { row -> int(row[0]) to (row[1] as? String).orEmpty() }
            }
            var next = RECORD_TABLES.size
            val sequences = results.last().associate { row -> row[0] as String to int(row[1]) }
            val maxIds = COUNTED_TABLES.associateWith { maxOf(int(results[next++].firstOrNull()?.firstOrNull()), sequences[it.name] ?: 0) }
            val links = results[next++].map { row -> FamilyLink(int(row[0]), int(row[1]), int(row[2]), int(row[3])) }
            val nameSeq = results[next++].associate { row -> int(row[0]) to int(row[1]) }
            val marks = results.subList(next, results.size - 1).flatten().mapNotNull { row -> row[0] as? String }.toSet()
            return BaseDatabase(records, maxIds, links, nameSeq, marks, sequences)
        }
    }
}
