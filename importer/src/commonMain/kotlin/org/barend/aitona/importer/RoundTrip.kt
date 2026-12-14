package org.barend.aitona.importer

import org.barend.aitona.importer.Schema as S

/** For tests: whether exporting and importing again keeps the data (the importer's and the CLI's tests) */
object RoundTrip {
    /** Columns that may differ: ids (counters follow the file's order), and what the exporter can't keep */
    private fun compared(table: Table, column: Column): Boolean {
        val name = column.name.lowercase()
        if (name == "id" || (name.endsWith("_id") && name != "xref_id") || column.name == COLUMN_MARK_TAG) return false
        // An inline source becomes a source record, with an XREF
        if (table == S.SOUR && name == "xref_id") return false
        // CHAN is written for records only (GEDCOM has it nowhere else), so not for a note written in place
        if (column.name == COLUMN_CHAN && table !in listOf(S.INDI, S.FAM, S.SOUR, S.REPO, S.OBJE)) return false
        return column.type != ColumnType.BLOB
    }

    private fun values(db: ImportedDatabase, table: Table, column: Column): List<String> =
        db.rows(table).mapNotNull { row -> row[column.name]?.toString()?.takeIf { it.isNotEmpty() } }.sorted()

    /** Differences between two imports, per table and column; empty when the data is the same */
    fun differences(first: ImportedDatabase, second: ImportedDatabase): List<String> = buildList {
        for (table in EXPORTED_TABLES) {
            if (first.count(table) != second.count(table)) add("${table.name}: ${first.count(table)} rows, then ${second.count(table)}")
            for (column in table.columns.filter { compared(table, it) }) {
                val before = values(first, table, column)
                val after = values(second, table, column)
                // A note or object with sources becomes a record, with an XREF: the ones before stay
                val onlyGained = column.name == "xref_id" && table in listOf(S.NOTE, S.OBJE) && after.containsAll(before)
                if (before != after && !onlyGained) {
                    val lost = (before - after.toSet()).take(3)
                    val gained = (after - before.toSet()).take(3)
                    add("${table.name}.${column.name}: ${before.size} values, then ${after.size}; lost $lost, gained $gained")
                }
            }
        }
    }

    fun export(db: ImportedDatabase): String = GedcomExporter(db::rows, ExportOptions("6 DEC 2026", "test.ged")).export()
}
