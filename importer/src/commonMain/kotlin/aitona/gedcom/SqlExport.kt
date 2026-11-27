package aitona.gedcom

/**
 * A parameterized insert statement for all rows of one table.
 * Values per row are in the order of the `?` placeholders.
 */
class TableInsert(val table: Table, val sql: String, val rows: List<List<Any?>>)

/**
 * Turns an [ImportedDatabase] into plain SQL (SQLite dialect), so that any
 * SQLite binding can write it: JDBC on the JVM, Cloudflare D1, the app.
 */
object SqlExport {
    /** DDL for the complete schema */
    fun createStatements(): List<String> = Schema.createStatements()

    /** One insert statement per non-empty table, with the values of all its rows */
    fun inserts(db: ImportedDatabase): List<TableInsert> =
        Schema.tables.mapNotNull { table ->
            val rows = db.rows(table)
            if (rows.isEmpty()) {
                null
            } else {
                val columns = table.columns.joinToString(", ") { it.name }
                val placeholders = table.columns.joinToString(", ") { "?" }
                TableInsert(
                    table,
                    "INSERT INTO ${table.name} ($columns) VALUES ($placeholders)",
                    rows.map { it.valuesInColumnOrder() },
                )
            }
        }
}
