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
     * The D1 migrations, generated from the schema: once applied, a migration never changes, so
     * new tables and columns come in a new one (a column says in which: Column.since). The
     * migrations before autoincrement and the foreign keys (docs/SCHEMA.md) are in
     * service/migrations_v1.
     */
    val migrations: List<Migration> = listOf(
        Migration("0001_schema.sql", 1, createdBy(1)),
        Migration(
            "0002_types_and_order.sql", 2, createdBy(2),
            // The links of notes and citations in their order until now: by id
            Schema.orderedLinks.map { link ->
                val owner = link.columns[1].name
                "UPDATE ${link.name} SET $COLUMN_SEQ = " +
                    "(SELECT count(*) FROM ${link.name} l WHERE l.$owner IS ${link.name}.$owner AND l.id <= ${link.name}.id)"
            },
        ),
        Migration("0003_portraits.sql", 3, createdBy(3)),
        Migration("0004_use_in.sql", 4, createdBy(4)),
        Migration("0005_edit_history.sql", 5, createdBy(5)),
        Migration("0006_login_failures.sql", 6, createdBy(6)),
        Migration("0007_login_failures_per_network.sql", 7, createdBy(7)),
        Migration("0008_wrong_data.sql", 8, createdBy(8)),
    )

    private fun createdBy(migration: Int) = (Schema.tables + Schema.programTables).filter { it.since == migration }

    /** One migration file. */
    fun migration(migration: Migration): String = buildString {
        appendLine("-- migrations/${migration.name}")
        appendLine("--   npx wrangler d1 migrations apply <database> --local    (and --remote)")
        appendLine("-- Generated from importer/src/commonMain/kotlin/org/barend/aitona/importer/Schema.kt: don't edit by hand.")
        appendLine()
        migration.statements().forEach { appendLine("$it;") }
    }

    /**
     * Insert statements for all rows, table by table. Only the columns that
     * have a value in at least one row of the table are listed.
     *
     * A record larger than [maxStatementBytes] (an image in gc_OBJE.object_data) is refused,
     * as D1 would. With [largeValues] (a SQLite file, which allows larger values when they are
     * bound) its binary values are left out of the insert and added to that list instead, to be
     * set afterwards, bound: UPDATE <table> SET <column> = ? WHERE id = <id>.
     */
    fun inserts(
        db: ImportedDatabase,
        maxStatementBytes: Int = MAX_STATEMENT_BYTES,
        largeValues: MutableList<LargeValue>? = null,
    ): List<String> =
        Schema.tables.flatMap { table -> tableInserts(table, db.rows(table), maxStatementBytes, largeValues) }

    /** A binary value left out of the inserts: [table]'s row [id], its [column] */
    class LargeValue(val table: Table, val id: Any?, val column: String, val value: ByteArray)

    private fun tableInserts(table: Table, rows: List<Row>, maxStatementBytes: Int, largeValues: MutableList<LargeValue>?): List<String> {
        if (rows.isEmpty()) return emptyList()
        val columns = table.columns.filter { column -> rows.any { it[column.name] != null } }
        val head = "INSERT INTO ${table.name} (${columns.joinToString(", ") { it.name }}) VALUES "

        val statements = mutableListOf<String>()
        val current = StringBuilder()
        var currentBytes = 0
        for (row in rows) {
            var tuple = columns.joinToString(", ", "(", ")") { sqlLiteral(row[it.name]) }
            if (largeValues != null && utf8Length(head) + utf8Length(tuple) > maxStatementBytes) {
                val large = columns.filter { row[it.name] is ByteArray }
                large.forEach { largeValues += LargeValue(table, row["id"], it.name, row[it.name] as ByteArray) }
                tuple = columns.joinToString(", ", "(", ")") { if (it in large) "NULL" else sqlLiteral(row[it.name]) }
            }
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

/**
 * A D1 migration: [number] is what Column.since refers to. It creates [tables] (with the columns
 * up to [number]), adds the columns of [number] to the tables that exist already, drops the ones
 * that Column.droppedIn says, and then runs [updates], such as filling a new column.
 */
class Migration(val name: String, val number: Int, val tables: List<Table>, val updates: List<String> = emptyList()) {
    fun statements(): List<String> {
        val created = Schema.createStatements(tables, upTo = number).takeIf { tables.isNotEmpty() }.orEmpty()
        // Only to the tables of earlier migrations: a later table doesn't exist yet
        val added = (Schema.tables + Schema.programTables).filter { it !in tables && it.since < number }.flatMap { table ->
            table.columns.filter { it.since == number }.map { "ALTER TABLE ${table.name} ADD COLUMN ${it.name} ${it.type.sql}" }
        }
        val dropped = (Schema.tables + Schema.programTables).filter { it !in tables && it.since < number }.flatMap { table ->
            table.columns.filter { it.droppedIn == number }.map { "ALTER TABLE ${table.name} DROP COLUMN ${it.name}" }
        }
        return created + added + dropped + updates
    }
}
