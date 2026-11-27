package aitona.cli

import aitona.gedcom.ImportedDatabase
import aitona.gedcom.SqlExport
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import java.sql.Types

/** Writes an imported database to a new SQLite file, in one transaction. */
object SqliteWriter {
    fun write(db: ImportedDatabase, file: File) {
        require(!file.exists()) { "$file already exists" }
        DriverManager.getConnection("jdbc:sqlite:${file.path}").use { connection ->
            connection.autoCommit = false
            try {
                connection.createStatement().use { statement ->
                    SqlExport.createStatements().forEach { statement.execute(it) }
                }
                insertAll(connection, db)
                connection.commit()
            } catch (e: Exception) {
                connection.rollback()
                throw e
            }
        }
    }

    private fun insertAll(connection: Connection, db: ImportedDatabase) {
        for (insert in SqlExport.inserts(db)) {
            connection.prepareStatement(insert.sql).use { statement ->
                for (row in insert.rows) {
                    row.forEachIndexed { i, value ->
                        val p = i + 1
                        when (value) {
                            null -> statement.setNull(p, Types.NULL)
                            is Int -> statement.setInt(p, value)
                            is Long -> statement.setLong(p, value)
                            is Double -> statement.setDouble(p, value)
                            is String -> statement.setString(p, value)
                            is ByteArray -> statement.setBytes(p, value)
                            else -> throw IllegalArgumentException("Unsupported value type ${value::class}")
                        }
                    }
                    statement.addBatch()
                }
                statement.executeBatch()
            }
        }
    }
}
