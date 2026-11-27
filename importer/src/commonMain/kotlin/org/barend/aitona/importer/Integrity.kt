package org.barend.aitona.importer

import org.barend.aitona.importer.Schema as S

/**
 * The consistency checks of a database: links to records that do not exist (dangling), and
 * records that nothing refers to (orphans). Each check is one SQL query that counts the rows it
 * finds (column `n`) and gives a few of their ids (column `ids`). Generated from the foreign keys
 * of the schema, so a new table is checked too. Used by the CLI (--check) and by the tests of
 * what deletes.
 *
 * With the foreign keys enforced (D1; the CLI) nothing dangles, and the triggers delete what has
 * one owner with it: what is left are unused notes and objects (see docs/SCHEMA.md).
 */
object Integrity {
    class Check(val description: String, val sql: String)

    /** The columns that refer to a row of [target], as table and column */
    private fun referrers(target: Table): List<Pair<Table, Column>> = S.tables.flatMap { table ->
        table.references.filter { it.references!!.table == target.name }.map { table to it }
    }

    private fun counted(from: String, where: String, id: String = "id") =
        "SELECT count(*) AS n, (SELECT group_concat($id) FROM (SELECT $id FROM $from WHERE $where LIMIT 10)) AS ids FROM $from WHERE $where"

    /** Links (and columns such as gc_NAME.indi_id) to a record that does not exist */
    private val dangling: List<Check> = S.tables.flatMap { table ->
        table.references.map { column ->
            val target = column.references!!.table
            Check(
                "${table.name}.${column.name} refers to a missing row of $target",
                counted(table.name, "${column.name} IS NOT NULL AND ${column.name} NOT IN (SELECT id FROM $target)"),
            )
        }
    }

    /**
     * Records that nothing refers to. A record with an XREF (a NOTE, OBJE, SOUR or REPO record of
     * GEDCOM) may stand alone; individuals always may. A family without members is an orphan.
     */
    private val orphans: List<Check> = listOf(S.FAM, S.EVEN, S.NOTE, S.CIT, S.OBJE, S.ADDR, S.OTHER, S.REFN).map { table ->
        // Its own links (link_NOTE_CIT for a note) are not references to it
        val uses = referrers(table).filter { (other, _) -> !other.name.startsWith("link_${table.name.removePrefix("gc_")}_") }
        val unused = uses.joinToString(" AND ") { (other, column) ->
            "id NOT IN (SELECT ${column.name} FROM ${other.name} WHERE ${column.name} IS NOT NULL)"
        }
        val standsAlone = if (table.columns.any { it.name == "xref_id" } && table != S.FAM) " AND (xref_id IS NULL OR xref_id = '')" else ""
        Check("${table.name} rows that nothing refers to", counted(table.name, unused + standsAlone))
    }

    val checks: List<Check> = dangling + orphans
}
