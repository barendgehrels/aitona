package org.barend.aitona.importer

/**
 * One record. Values are Int, Long, Double, String, ByteArray or null.
 */
class Row(val table: Table) {
    private val values = HashMap<String, Any?>()

    operator fun get(column: String): Any? = values[table.column(column).name]

    operator fun set(column: String, value: Any?) {
        values[table.column(column).name] = value
    }

    fun string(column: String): String = get(column) as? String ?: ""

    fun int(column: String): Int? = get(column) as? Int

    /** Appends a line to a text field, like AddString in the original importer. */
    fun appendLine(column: String, line: String) {
        val existing = string(column).trim()
        set(column, if (existing.isNotEmpty()) existing + "\n" + line else line)
    }

    /** Values in the order of [Table.columns]. */
    fun valuesInColumnOrder(): List<Any?> = table.columns.map { values[it.name] }
}

/**
 * The imported records, in memory, per table.
 *
 * The importer follows the original "append, then keep editing the current
 * record" pattern of the Delphi datasets: [append] adds a row and makes it
 * the current row of that table; later GEDCOM lines may still modify it
 * through [current].
 */
class ImportedDatabase {
    private val rows: Map<Table, MutableList<Row>> = Schema.tables.associateWith { mutableListOf() }

    fun append(table: Table): Row = Row(table).also { rows.getValue(table).add(it) }

    /** The last appended row of [table]. */
    fun current(table: Table): Row =
        rows.getValue(table).lastOrNull() ?: throw IllegalStateException("No current record in ${table.name}")

    fun rows(table: Table): List<Row> = rows.getValue(table)

    fun count(table: Table): Int = rows.getValue(table).size

    /**
     * Leaves out what refers to a record that isn't there (a reference to an XREF not in the
     * file), as the foreign keys would refuse it: a row that refers to it goes, or for a SET NULL
     * reference only the value. A table comes after the ones it refers to, so one pass is enough.
     * [isMissing]: whether a referenced record (of the table, with that id) is missing; by default
     * it is not in this database. Returns how many rows went.
     */
    fun removeDangling(isMissing: ((table: String, id: Any?) -> Boolean)? = null): Int {
        var removed = 0
        // A table's ids, once the tables before it are done (it doesn't change after that)
        val ids = HashMap<String, Set<Any?>>()
        fun idsOf(name: String) = ids.getOrPut(name) { rows.entries.first { it.key.name == name }.value.mapTo(HashSet()) { it["id"] } }
        for (table in Schema.tables) {
            if (table.references.isEmpty()) continue
            val list = rows.getValue(table)
            val before = list.size
            list.removeAll { row ->
                table.references.any { column ->
                    val reference = column.references!!
                    val value = row[column.name] ?: return@any false
                    val missing = isMissing?.invoke(reference.table, value) ?: (value !in idsOf(reference.table))
                    if (missing && reference.onDelete == OnDelete.SET_NULL) row[column.name] = null
                    missing && reference.onDelete != OnDelete.SET_NULL
                }
            }
            removed += before - list.size
        }
        return removed
    }
}
