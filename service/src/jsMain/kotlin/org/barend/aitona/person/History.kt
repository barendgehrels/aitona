package org.barend.aitona.person

import org.barend.aitona.importer.Table
import org.barend.aitona.importer.Schema as S

/** The actions in ai_edit_history */
const val HISTORY_INSERT = "insert"
const val HISTORY_UPDATE = "update"
const val HISTORY_DELETE = "delete"
const val HISTORY_IMPORT = "import"

/**
 * The rows of ai_edit_history for one request of [userId] (null: unknown): one per changed record,
 * appended to the same batch as the change, so the one never goes without the other. The action
 * is what happened: insert, update or delete of the record, or of the part of it that the detail
 * names ("link to individual 12", "arrow to individual 12"). [changed] is
 * the change date of gcCHAN ("2026-12-06 10:15:00", UTC); the history stores it as ISO 8601.
 */
internal class History(private val userId: Int?, changed: String) {
    private val at = changed.replace(' ', 'T') + "Z"

    /** The record of [table] just inserted (the highest id): right after its insert */
    fun inserted(table: Table, detail: String?): SqlStatement =
        statement(HISTORY_INSERT, table, "(SELECT max(id) FROM ${table.name})", null, detail)

    /** A record that was inserted with a known [id] */
    fun inserted(table: Table, id: Int, detail: String?): SqlStatement = statement(HISTORY_INSERT, table, "?", id, detail)

    fun updated(table: Table, id: Int, detail: String?): SqlStatement = statement(HISTORY_UPDATE, table, "?", id, detail)

    fun deleted(table: Table, id: Int, detail: String? = null): SqlStatement = statement(HISTORY_DELETE, table, "?", id, detail)

    /** An import: one row for the whole file */
    fun imported(detail: String): SqlStatement = SqlStatement(INSERT + "VALUES (?, ?, ?, NULL, NULL, ?)", listOf(userId, at, HISTORY_IMPORT, detail))

    private fun statement(action: String, table: Table, idSql: String, id: Int?, detail: String?): SqlStatement =
        SqlStatement(
            INSERT + "VALUES (?, ?, ?, ?, $idSql, ?)",
            listOf(userId, at, action, table.name) + listOfNotNull(id) + detail?.ifEmpty { null },
        )

    private companion object {
        val INSERT = "INSERT INTO ${S.EDIT_HISTORY.name} (user_id, at, action, table_name, record_id, detail) "
    }
}

/** The names of the fields whose two values differ, comma-separated; null when none */
internal fun changedFields(vararg fields: Pair<String, Boolean>): String? =
    fields.filter { it.second }.joinToString(", ") { it.first }.ifEmpty { null }

/** A stored text as an edit has it: empty is none */
internal fun String?.orNone(): String? = this?.ifEmpty { null }
