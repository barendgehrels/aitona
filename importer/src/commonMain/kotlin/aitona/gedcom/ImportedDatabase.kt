package aitona.gedcom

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
}
