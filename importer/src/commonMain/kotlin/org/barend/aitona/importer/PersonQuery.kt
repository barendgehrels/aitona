package org.barend.aitona.importer

import org.barend.aitona.importer.Schema as S

/**
 * The SQL that returns the details of one individual (parameter ?1, the id) as one JSON text
 * (column `person`; no row for an unknown id), in the shape of core's PersonResponse.
 * Like [TreeQuery]: SQLite builds the JSON, the service passes it on.
 */
object PersonQuery {
    private val partner = "${S.ROLE_HUSB}, ${S.ROLE_WIFE}"

    /**
     * The citations linked through [link] to the owner `[ownerColumn] = [owner]` (an expression of
     * the query around it), in their order, as PersonCitation
     */
    private fun citationsOf(link: Table, ownerColumn: String, owner: String) = """
        json((SELECT json_group_array(json_object(
              'id', ci.id, 'source', ci.sour_id, 'title', coalesce(ci.gcTITL, ci.gcABBR),
              'page', ci.gcPAGE, 'quality', ci.gcQUAY, 'text', ci.gcTEXT, 'eventType', ci.gcEVEN, 'role', ci.gcROLE)) FROM (
          SELECT ct.id, ct.sour_id, sr.gcTITL, sr.gcABBR, ct.gcPAGE, ct.gcQUAY, ct.gcTEXT, ct.gcEVEN, ct.gcROLE
          FROM ${link.name} cl JOIN ${S.CIT.name} ct ON ct.id = cl.cit_id LEFT JOIN ${S.SOUR.name} sr ON sr.id = ct.sour_id
          WHERE cl.$ownerColumn = $owner ORDER BY cl.seq IS NULL, cl.seq, cl.id) ci))"""

    /**
     * The notes linked through [link] to the owner `[ownerColumn] = [owner]` (an expression of the
     * query around it), in their order, as PersonNote
     */
    private fun notesOf(link: Table, ownerColumn: String, owner: String) = """
        json((SELECT json_group_array(json_object(
              'id', t.id, 'text', t.gcNote, 'type', t.notetype, 'useIn', t.use_in,
              'citations', (SELECT count(*) FROM ${S.LINK_NOTE_CIT.name} c WHERE c.note_id = t.id),
              'shared', CASE WHEN (${noteUses("t.id")}) > 1 THEN json('true') ELSE json('false') END,
              'cited', ${citationsOf(S.LINK_NOTE_CIT, "note_id", "t.id")})) FROM (
          SELECT nt.id, nt.gcNote, nt.notetype, nt.use_in FROM ${link.name} nl JOIN ${S.NOTE.name} nt ON nt.id = nl.note_id
          WHERE nl.$ownerColumn = $owner AND nt.gcNote IS NOT NULL ORDER BY nl.seq IS NULL, nl.seq, nl.id) t))"""

    /** The individuals linked to object o, with their arrows: from left to right, then those without */
    private val mediaPeople = """
        json((SELECT json_group_array(json_object('id', p.indi_id, 'x', p.pos_x, 'y', p.pos_y)) FROM (
          SELECT l.indi_id, a.pos_x, a.pos_y FROM ${S.LINK_INDI_OBJE.name} l
          LEFT JOIN ${S.ARROWS.name} a ON a.indi_id = l.indi_id AND a.obje_id = l.obje_id
          WHERE l.obje_id = o.id ORDER BY a.pos_x IS NULL, a.pos_x, l.id) p))"""

    /** The crop of a portrait as core's Crop, from the columns of link_INDI_OBJE (or a select of them) [alias]; null without one */
    fun cropObject(alias: String) = """
        CASE WHEN $alias.crop_w IS NULL THEN NULL
             ELSE json_object('x', $alias.crop_x, 'y', $alias.crop_y, 'w', $alias.crop_w, 'h', $alias.crop_h) END"""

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
          SELECT l.seq, l.id AS link, n.id, n.gcNote, n.notetype, n.use_in, NULL AS family
          FROM ${S.LINK_INDI_NOTE.name} l JOIN ${S.NOTE.name} n ON n.id = l.note_id WHERE l.indi_id = ?1
          UNION ALL
          SELECT l.seq, l.id, n.id, n.gcNote, n.notetype, n.use_in, l.fam_id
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
          'resn', i.gcRESN,
          'useIn', i.use_in,
          'refns', json((SELECT json_group_array(json_object('id', r.id, 'value', r.gcRefn, 'type', r.gcType)) FROM (
            SELECT r.* FROM ${S.LINK_INDI_REFN.name} l JOIN ${S.REFN.name} r ON r.id = l.refn_id
            WHERE l.indi_id = ?1 ORDER BY l.id) r)),
          'names', json((SELECT json_group_array(json_object(
              'id', n.id, 'code', n.code, 'gedcom', n.gcName,
              'name', n.searchname, 'given', n.gcGIVN, 'surname', n.gcSURN,
              'prefix', n.gcNPFX, 'suffix', n.gcNSFX, 'nickname', n.gcNICK, 'type', n.gcTYPE, 'useIn', n.use_in,
              'wrong', json(CASE WHEN n.$COLUMN_IS_WRONG = 1 THEN 'true' ELSE 'false' END),
              'citations', (SELECT count(*) FROM ${S.LINK_NAME_CIT.name} c WHERE c.name_id = n.id),
              'notes', ${notesOf(S.LINK_NAME_NOTE, "name_id", "n.id")},
              'cited', ${citationsOf(S.LINK_NAME_CIT, "name_id", "n.id")}))
            FROM (SELECT * FROM ${S.NAME.name} WHERE indi_id = ?1 ORDER BY seq, id) n)),
          'events', json((SELECT json_group_array(json_object(
              'id', e.id, 'code', e.code, 'attribute', e.attribute, 'date', e.gcDate, 'sortDate', e.sort_date,
              'place', e.gcPLAC, 'age', e.gcAge, 'type', e.gcTYPE, 'cause', e.gcCAUS, 'family', e.family, 'useIn', e.use_in,
              'husbandAge', e.HUSB_AGE, 'wifeAge', e.WIFE_AGE,
              'wrong', json(CASE WHEN e.$COLUMN_IS_WRONG = 1 THEN 'true' ELSE 'false' END),
              'notes', ${notesOf(S.LINK_EVEN_NOTE, "even_id", "e.id")},
              'citations', (SELECT count(*) FROM ${S.LINK_EVEN_CIT.name} c WHERE c.even_id = e.id),
              'cited', ${citationsOf(S.LINK_EVEN_CIT, "even_id", "e.id")}))
            FROM (SELECT * FROM all_events ORDER BY sort_date IS NULL, sort_date, id) e)),
          'notes', json((SELECT json_group_array(json_object(
              'id', n.id, 'text', n.gcNote, 'type', n.notetype, 'family', n.family, 'useIn', n.use_in,
              'citations', (SELECT count(*) FROM ${S.LINK_NOTE_CIT.name} c WHERE c.note_id = n.id),
              'shared', CASE WHEN (${noteUses("n.id")}) > 1 THEN json('true') ELSE json('false') END,
              'cited', ${citationsOf(S.LINK_NOTE_CIT, "note_id", "n.id")}))
            FROM (SELECT * FROM all_notes ORDER BY family IS NOT NULL, family, seq IS NULL, seq, link) n)),
          'cited', ${citationsOf(S.LINK_INDI_CIT, "indi_id", "?1")},
          'media', json((SELECT json_group_array(json_object(
              'id', o.id, 'title', o.gcTITL, 'file', o.gcFILE, 'form', o.gcFORM, 'date', o.gcDate,
              'sha256', o.sha256, 'contentType', o.content_type,
              'display', CASE WHEN o.display_key IS NULL THEN json('false') ELSE json('true') END,
              'width', o.width, 'height', o.height, 'byteCount', o.byte_count,
              'shared', CASE WHEN (${objectUses("o.id")}) > 1 THEN json('true') ELSE json('false') END,
              'portrait', CASE WHEN o.is_portrait = 1 THEN json('true') ELSE json('false') END,
              'crop', ${cropObject("o")},
              'notes', ${notesOf(S.LINK_OBJE_NOTE, "obje_id", "o.id")},
              'people', $mediaPeople))
            FROM (SELECT o.id, o.gcTITL, o.gcFILE, o.gcFORM, o.gcDate,
                         m.sha256, m.content_type, m.display_key, m.width, m.height, m.byte_count,
                         l.is_portrait, l.crop_x, l.crop_y, l.crop_w, l.crop_h
                  FROM ${S.LINK_INDI_OBJE.name} l
                  JOIN ${S.OBJE.name} o ON o.id = l.obje_id
                  LEFT JOIN ${S.MEDIA.name} m ON m.file = o.gcFILE
                  WHERE l.indi_id = ?1 ORDER BY l.id) o))
        ) AS person
        FROM ${S.INDI.name} i WHERE i.id = ?1
    """.trimIndent()
}
