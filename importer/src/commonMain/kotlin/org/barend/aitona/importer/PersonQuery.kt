package org.barend.aitona.importer

import org.barend.aitona.importer.Schema as S

/**
 * The SQL that returns the details of one individual (parameter ?1, the id) as one JSON text
 * (column `person`; no row for an unknown id), in the shape of core's PersonResponse.
 * Like [TreeQuery]: SQLite builds the JSON, the service passes it on.
 */
object PersonQuery {
    private val partner = "${S.ROLE_HUSB}, ${S.ROLE_WIFE}"

    /** The note texts of an event, in order */
    private val eventNotes = """
        json((SELECT json_group_array(t.gcNote) FROM (
          SELECT n.gcNote FROM ${S.LINK_EVEN_NOTE.name} l JOIN ${S.NOTE.name} n ON n.id = l.note_id
          WHERE l.even_id = e.id AND n.gcNote IS NOT NULL ORDER BY l.id) t))"""

    /** The individuals linked to object o, with their arrows: from left to right, then those without */
    private val mediaPeople = """
        json((SELECT json_group_array(json_object('id', p.indi_id, 'x', p.pos_x, 'y', p.pos_y)) FROM (
          SELECT l.indi_id, a.pos_x, a.pos_y FROM ${S.LINK_INDI_OBJE.name} l
          LEFT JOIN ${S.ARROWS.name} a ON a.indi_id = l.indi_id AND a.obje_id = l.obje_id
          WHERE l.obje_id = o.id ORDER BY a.pos_x IS NULL, a.pos_x, l.id) p))"""

    /** How often the note with the id [noteId] (an SQL expression) is used: its links, except its own (to its sources) */
    fun noteUses(noteId: String): String =
        S.tables.filter { table -> table.columns.any { it.name == "note_id" } && !table.name.startsWith("link_NOTE_") }
            .joinToString(" + ") { "(SELECT count(*) FROM ${it.name} WHERE note_id = $noteId)" }

    /** How often the multimedia object with the id [objectId] (an SQL expression) is used: its links, except its own */
    fun objectUses(objectId: String): String =
        S.tables.filter { table -> table.columns.any { it.name == "obje_id" } && !table.name.startsWith("link_OBJE_") }
            .joinToString(" + ") { "(SELECT count(*) FROM ${it.name} WHERE obje_id = $objectId)" }

    val SQL: String = """
        WITH
        families AS (
          SELECT DISTINCT fam_id FROM ${S.LINK_INDI_FAM.name} WHERE indi_id = ?1 AND roletype IN ($partner)
        ),
        all_events AS (
          SELECT e.*, NULL AS family FROM ${S.LINK_INDI_EVEN.name} l JOIN ${S.EVEN.name} e ON e.id = l.even_id
          WHERE l.indi_id = ?1
          UNION ALL
          SELECT e.*, l.fam_id AS family FROM ${S.LINK_FAM_EVEN.name} l JOIN ${S.EVEN.name} e ON e.id = l.even_id
          WHERE l.fam_id IN (SELECT fam_id FROM families)
        ),
        all_notes AS (
          SELECT l.id AS seq, n.id, n.gcNote, n.notetype, NULL AS family
          FROM ${S.LINK_INDI_NOTE.name} l JOIN ${S.NOTE.name} n ON n.id = l.note_id WHERE l.indi_id = ?1
          UNION ALL
          SELECT l.id + 1000000000, n.id, n.gcNote, n.notetype, l.fam_id
          FROM ${S.LINK_FAM_NOTE.name} l JOIN ${S.NOTE.name} n ON n.id = l.note_id
          WHERE l.fam_id IN (SELECT fam_id FROM families)
        )
        SELECT json_object(
          'id', i.id,
          'xrefId', i.xref_id,
          'sex', i.gcSEX,
          'rin', i.gcRIN,
          'rfn', i.gcRFN,
          'afn', i.gcAFN,
          'refns', json((SELECT json_group_array(json_object('value', r.gcRefn, 'type', r.gcType)) FROM (
            SELECT r.* FROM ${S.LINK_INDI_REFN.name} l JOIN ${S.REFN.name} r ON r.id = l.refn_id
            WHERE l.indi_id = ?1 ORDER BY l.id) r)),
          'names', json((SELECT json_group_array(json_object(
              'id', n.id, 'code', n.code, 'gedcom', n.gcName,
              'name', n.searchname, 'given', n.gcGIVN, 'surname', n.gcSURN,
              'prefix', n.gcNPFX, 'suffix', n.gcNSFX, 'nickname', n.gcNICK,
              'citations', (SELECT count(*) FROM ${S.LINK_NAME_CIT.name} c WHERE c.name_id = n.id)))
            FROM (SELECT * FROM ${S.NAME.name} WHERE indi_id = ?1 ORDER BY seq, id) n)),
          'events', json((SELECT json_group_array(json_object(
              'id', e.id, 'code', e.code, 'attribute', e.attribute, 'date', e.gcDate, 'sortDate', e.sort_date,
              'place', e.gcPLAC, 'age', e.gcAge, 'type', e.gcTYPE, 'cause', e.gcCAUS, 'family', e.family,
              'notes', $eventNotes,
              'citations', (SELECT count(*) FROM ${S.LINK_EVEN_CIT.name} c WHERE c.even_id = e.id)))
            FROM (SELECT * FROM all_events ORDER BY sort_date IS NULL, sort_date, id) e)),
          'notes', json((SELECT json_group_array(json_object(
              'id', n.id, 'text', n.gcNote, 'type', n.notetype, 'family', n.family,
              'citations', (SELECT count(*) FROM ${S.LINK_NOTE_CIT.name} c WHERE c.note_id = n.id),
              'shared', CASE WHEN (${noteUses("n.id")}) > 1 THEN json('true') ELSE json('false') END))
            FROM (SELECT * FROM all_notes ORDER BY seq) n)),
          'media', json((SELECT json_group_array(json_object(
              'id', o.id, 'title', o.gcTITL, 'file', o.gcFILE, 'form', o.gcFORM,
              'sha256', o.sha256, 'contentType', o.content_type,
              'display', CASE WHEN o.display_key IS NULL THEN json('false') ELSE json('true') END,
              'width', o.width, 'height', o.height,
              'shared', CASE WHEN (${objectUses("o.id")}) > 1 THEN json('true') ELSE json('false') END,
              'people', $mediaPeople))
            FROM (SELECT o.id, o.gcTITL, o.gcFILE, o.gcFORM,
                         m.sha256, m.content_type, m.display_key, m.width, m.height
                  FROM ${S.LINK_INDI_OBJE.name} l
                  JOIN ${S.OBJE.name} o ON o.id = l.obje_id
                  LEFT JOIN ${S.MEDIA.name} m ON m.file = o.gcFILE
                  WHERE l.indi_id = ?1 ORDER BY l.id) o))
        ) AS person
        FROM ${S.INDI.name} i WHERE i.id = ?1
    """.trimIndent()
}
