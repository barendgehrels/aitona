package org.barend.aitona.importer

/**
 * Turns an [ImportedDatabase] into plain SQL (SQLite dialect), so that any
 * SQLite binding can write it: JDBC on the JVM, Cloudflare D1 in the service.
 *
 * The inserts are written for D1's limits: few statements, each a multi-row
 * INSERT with the values as literals (no bound parameters, of which D1
 * allows only 100 per query), each below [MAX_STATEMENT_BYTES].
 */
object SqlExport {
    /** D1 refuses statements over 100 KB; keep some margin. */
    const val MAX_STATEMENT_BYTES = 90_000

    /** DDL for the complete schema; idempotent. */
    fun createStatements(): List<String> = Schema.createStatements()

    /**
     * Empties every table, before a new import replaces the data: a table before the ones it
     * refers to, so that a source is no longer cited when it goes.
     */
    fun deleteStatements(): List<String> = Schema.tables.reversed().map { "DELETE FROM ${it.name}" }

    /** Rows written by [inserts], as D1 counts them: every record, and every index entry. */
    fun rowsWritten(db: ImportedDatabase): Int =
        Schema.tables.sumOf { db.count(it) * (1 + it.indexed.size) }

    /**
     * The D1 migrations, generated from the schema: once applied, a migration never changes,
     * so new tables come in a new one. The migrations before autoincrement and the foreign keys
     * (docs/SCHEMA.md) are in service/migrations_v1.
     */
    val migrations: List<Pair<String, List<Table>>> = listOf(
        "0001_schema.sql" to Schema.tables + Schema.programTables,
    )

    /** One migration file. */
    fun migration(name: String, tables: List<Table>): String = buildString {
        appendLine("-- migrations/$name")
        appendLine("--   npx wrangler d1 migrations apply <database> --local    (and --remote)")
        appendLine("-- Generated from importer/src/commonMain/kotlin/org/barend/aitona/importer/Schema.kt: don't edit by hand.")
        appendLine()
        Schema.createStatements(tables).forEach { appendLine("$it;") }
    }

    /**
     * Insert statements for all rows, table by table. Only the columns that
     * have a value in at least one row of the table are listed.
     */
    fun inserts(db: ImportedDatabase, maxStatementBytes: Int = MAX_STATEMENT_BYTES): List<String> =
        Schema.tables.flatMap { table -> tableInserts(table, db.rows(table), maxStatementBytes) }

    private fun tableInserts(table: Table, rows: List<Row>, maxStatementBytes: Int): List<String> {
        if (rows.isEmpty()) return emptyList()
        val columns = table.columns.filter { column -> rows.any { it[column.name] != null } }
        val head = "INSERT INTO ${table.name} (${columns.joinToString(", ") { it.name }}) VALUES "

        val statements = mutableListOf<String>()
        val current = StringBuilder()
        var currentBytes = 0
        for (row in rows) {
            val tuple = columns.joinToString(", ", "(", ")") { sqlLiteral(row[it.name]) }
            val tupleBytes = utf8Length(tuple)
            if (utf8Length(head) + tupleBytes > maxStatementBytes) {
                throw IllegalArgumentException(
                    "A record of ${table.name} (id ${row["id"]}) is too large for one statement: $tupleBytes bytes",
                )
            }
            if (current.isNotEmpty() && currentBytes + 2 + tupleBytes > maxStatementBytes) {
                statements.add(current.toString())
                current.clear()
            }
            if (current.isEmpty()) {
                current.append(head)
                currentBytes = utf8Length(head)
            } else {
                current.append(", ")
                currentBytes += 2
            }
            current.append(tuple)
            currentBytes += tupleBytes
        }
        if (current.isNotEmpty()) statements.add(current.toString())
        return statements
    }

    /** A value as SQLite literal. Strings are quoted with ' doubled, so any text is safe. */
    fun sqlLiteral(value: Any?): String = when (value) {
        null -> "NULL"
        is Int, is Long -> value.toString()
        is Double -> {
            require(value.isFinite()) { "Not a finite number: $value" }
            value.toString()
        }
        is String -> "'" + value.replace("\u0000", "").replace("'", "''") + "'"
        is ByteArray -> "X'" + value.joinToString("") { (it.toInt() and 0xFF).toString(16).padStart(2, '0') } + "'"
        else -> throw IllegalArgumentException("Unsupported value type ${value::class}")
    }

    private fun utf8Length(s: String): Int {
        var n = 0
        var i = 0
        while (i < s.length) {
            val c = s[i]
            n += when {
                c.code < 0x80 -> 1
                c.code < 0x800 -> 2
                c.isHighSurrogate() -> {
                    i++ // the pair is 4 bytes
                    4
                }
                else -> 3
            }
            i++
        }
        return n
    }
}
