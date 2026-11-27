package org.barend.aitona.person

import org.barend.aitona.importer.PersonQuery
import org.barend.aitona.importer.Schema as S

// What goes when a record goes is mostly the database's work (docs/SCHEMA.md): the foreign keys
// delete the links and the names of an individual, the triggers what has one owner (events,
// citations, addresses, reference numbers, other lines). Notes and multimedia objects may be
// shared, so they stay when their last link goes; the service removes the inline ones afterwards.

/** "SELECT value FROM json_each(?)" with the ids as one JSON argument: a query that no delete changes */
internal fun idsQuery(ids: List<Int>): Pair<String, List<Any?>> =
    "SELECT value FROM json_each(?)" to listOf(ids.joinToString(",", "[", "]"))

/**
 * Deletes the inline multimedia objects and notes (without an XREF, so nothing can refer to them
 * again) that nothing uses anymore. The objects first: their notes may be unused after them.
 */
internal fun unusedStatements(): List<SqlStatement> = listOf(
    SqlStatement(
        "DELETE FROM ${S.OBJE.name} WHERE (xref_id IS NULL OR xref_id = '') AND (${PersonQuery.objectUses("${S.OBJE.name}.id")}) = 0",
        emptyList(),
    ),
    SqlStatement(
        "DELETE FROM ${S.NOTE.name} WHERE (xref_id IS NULL OR xref_id = '') AND (${PersonQuery.noteUses("${S.NOTE.name}.id")}) = 0",
        emptyList(),
    ),
)
