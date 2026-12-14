package org.barend.aitona.cli

import org.barend.aitona.importer.BaseDatabase
import org.barend.aitona.importer.EXPORTED_TABLES
import org.barend.aitona.importer.ImportedDatabase
import org.barend.aitona.importer.Row
import org.barend.aitona.importer.Integrity
import org.barend.aitona.importer.SqlExport
import org.barend.aitona.importer.Table
import org.barend.aitona.importer.exportQuery
import org.barend.aitona.importer.exportRow
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.util.Properties

/**
 * Writes an imported database to a new SQLite file, or adds one to an existing file, in one
 * transaction. It runs the same statements as the service does on D1, except that a large image
 * kept in the database is set afterwards, bound: D1 refuses it, SQLite allows it. And reads one for an export.
 */
object SqliteWriter {
    fun write(db: ImportedDatabase, file: File) {
        require(!file.exists()) { "$file already exists" }
        transaction(file) { connection ->
            connection.createStatement().use { statement -> SqlExport.createStatements().forEach { statement.execute(it) } }
            insert(connection, db)
        }
    }

    /** What an additions import needs to know of [file] */
    fun readBase(file: File): BaseDatabase {
        require(file.isFile) { "$file does not exist" }
        connect(file).use { connection ->
            val results = BaseDatabase.QUERIES.map { sql ->
                connection.createStatement().use { statement ->
                    statement.executeQuery(sql).use { rows ->
                        val columns = rows.metaData.columnCount
                        buildList { while (rows.next()) add((1..columns).map { rows.getObject(it) }) }
                    }
                }
            }
            return BaseDatabase.fromResults(results)
        }
    }

    /** The rows of [file] as the exporter reads them, per table */
    fun readForExport(file: File): Map<Table, List<Row>> {
        require(file.isFile) { "$file does not exist" }
        connect(file).use { connection ->
            return EXPORTED_TABLES.associateWith { table ->
                connection.createStatement().use { statement ->
                    statement.executeQuery(exportQuery(table)).use { rows ->
                        val columns = rows.metaData.columnCount
                        buildList { while (rows.next()) add(exportRow(table, (1..columns).map { rows.getObject(it) })) }
                    }
                }
            }
        }
    }

    /** The checks of Integrity that find something in [file]: description, count, some ids */
    fun check(file: File): List<Triple<String, Int, String>> {
        connect(file).use { connection ->
            return Integrity.checks.mapNotNull { check ->
                connection.createStatement().use { statement ->
                    statement.executeQuery(check.sql).use { rows ->
                        rows.next()
                        val count = rows.getInt("n")
                        if (count == 0) null else Triple(check.description, count, rows.getString("ids").orEmpty())
                    }
                }
            }
        }
    }

    /** Adds the rows of an additions import to [file]: only inserts, all or nothing */
    fun add(db: ImportedDatabase, file: File) {
        require(file.isFile) { "$file does not exist" }
        transaction(file) { connection ->
            insert(connection, db)
        }
    }

    /** The rows of [db]: the same inserts as on D1, then the large values (images) bound, which SQLite allows */
    private fun insert(connection: Connection, db: ImportedDatabase) {
        val large = mutableListOf<SqlExport.LargeValue>()
        connection.createStatement().use { statement -> SqlExport.inserts(db, largeValues = large).forEach { statement.execute(it) } }
        for (value in large) {
            connection.prepareStatement("UPDATE ${value.table.name} SET ${value.column} = ? WHERE id = ?").use { update ->
                update.setBytes(1, value.value)
                update.setObject(2, value.id)
                update.executeUpdate()
            }
        }
    }

        /** A connection that enforces the foreign keys, as D1 does (SQLite doesn't by default) */
    fun connect(file: File): Connection =
        DriverManager.getConnection("jdbc:sqlite:${file.path}", Properties().apply { setProperty("foreign_keys", "true") })

    private fun transaction(file: File, block: (Connection) -> Unit) {
        connect(file).use { connection ->
            connection.autoCommit = false
            try {
                block(connection)
                connection.commit()
            } catch (e: Exception) {
                connection.rollback()
                throw e
            }
        }
    }
}
