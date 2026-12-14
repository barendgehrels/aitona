package org.barend.aitona.importer

import org.barend.aitona.importer.Schema as S

/**
 * The SQL that returns the index of the whole family tree as one JSON text (one row, column
 * `tree`), in the shape of core's TreeResponse. SQLite builds the JSON itself, so the service
 * only passes it on: no parsing or encoding in the worker.
 *
 * Kept here, next to the schema it depends on, so that it is tested on SQLite with the JVM
 * (see the cli tests).
 */
object TreeQuery {
    private fun roles(vararg roles: Int) = roles.joinToString(", ")

    /** The first event with [code] per individual, as a CTE */
    private fun firstEvent(name: String, code: String) = """
        $name AS (
          SELECT l.indi_id, e.gcDate, e.sort_date, e.gcPLAC,
                 row_number() OVER (PARTITION BY l.indi_id ORDER BY e.id) AS rn
          FROM ${S.LINK_INDI_EVEN.name} l JOIN ${S.EVEN.name} e ON e.id = l.even_id
          WHERE e.code = '$code'
        )"""

    private fun eventObject(alias: String) = """
        CASE WHEN $alias.indi_id IS NULL THEN NULL
             ELSE json_object('date', $alias.gcDate, 'sortDate', $alias.sort_date, 'place', $alias.gcPLAC) END"""

    // json(...) around a subquery keeps it JSON, instead of a string with JSON in it
    val SQL: String = """
        WITH
        ${firstEvent("births", "BIRT")},
        ${firstEvent("deaths", "DEAT")},
        names AS (
          SELECT indi_id, searchname, gcSURN,
                 row_number() OVER (PARTITION BY indi_id ORDER BY seq, id) AS rn
          FROM ${S.NAME.name}
        ),
        marriages AS (
          SELECT l.fam_id, e.gcDate, e.sort_date, e.gcPLAC,
                 row_number() OVER (PARTITION BY l.fam_id ORDER BY e.id) AS rn
          FROM ${S.LINK_FAM_EVEN.name} l JOIN ${S.EVEN.name} e ON e.id = l.even_id
          WHERE e.code = 'MARR'
        ),
        used_names AS (
          SELECT indi_id, json_group_array(json_object('name', searchname, 'surname', gcSURN, 'useIn', use_in)) AS list
          FROM (SELECT * FROM ${S.NAME.name} WHERE use_in IS NOT NULL ORDER BY indi_id, seq, id)
          GROUP BY indi_id
        ),
        portraits AS (
          SELECT l.indi_id, m.sha256, l.crop_x, l.crop_y, l.crop_w, l.crop_h,
                 row_number() OVER (PARTITION BY l.indi_id ORDER BY l.id) AS rn
          FROM ${S.LINK_INDI_OBJE.name} l
          JOIN ${S.OBJE.name} o ON o.id = l.obje_id
          JOIN ${S.MEDIA.name} m ON m.file = o.gcFILE
          WHERE l.is_portrait = 1 AND m.display_key IS NOT NULL
        )
        SELECT json_object(
          'individuals', json((
            SELECT json_group_array(json_object(
              'id', i.id,
              'name', n.searchname,
              'surname', n.gcSURN,
              'sex', i.gcSEX,
              'birth', ${eventObject("b")},
              'death', ${eventObject("d")},
              'useIn', i.use_in,
              'names', CASE WHEN un.list IS NULL THEN json('[]') ELSE json(un.list) END,
              'portrait', CASE WHEN p.indi_id IS NULL THEN NULL
                               ELSE json_object('sha256', p.sha256, 'crop', ${PersonQuery.cropObject("p")}) END
            ))
            FROM (SELECT * FROM ${S.INDI.name} ORDER BY id) i
            LEFT JOIN names n ON n.indi_id = i.id AND n.rn = 1
            LEFT JOIN births b ON b.indi_id = i.id AND b.rn = 1
            LEFT JOIN deaths d ON d.indi_id = i.id AND d.rn = 1
            LEFT JOIN portraits p ON p.indi_id = i.id AND p.rn = 1
            LEFT JOIN used_names un ON un.indi_id = i.id
          )),
          'families', json((
            SELECT json_group_array(json_object(
              'id', f.id,
              'husband', (SELECT indi_id FROM ${S.LINK_INDI_FAM.name}
                          WHERE fam_id = f.id AND roletype = ${S.ROLE_HUSB} ORDER BY id LIMIT 1),
              'wife', (SELECT indi_id FROM ${S.LINK_INDI_FAM.name}
                       WHERE fam_id = f.id AND roletype = ${S.ROLE_WIFE} ORDER BY id LIMIT 1),
              'married', json((SELECT json_object('date', m.gcDate, 'sortDate', m.sort_date, 'place', m.gcPLAC)
                               FROM marriages m WHERE m.fam_id = f.id AND m.rn = 1)),
              'children', json((
                SELECT json_group_array(json_object(
                  'id', c.indi_id,
                  'adopted', CASE WHEN c.roletype = ${S.ROLE_ADOPTED_CHILD} THEN json('true') ELSE json('false') END
                ))
                FROM (SELECT indi_id, roletype FROM ${S.LINK_INDI_FAM.name}
                      WHERE fam_id = f.id AND roletype IN (${roles(S.ROLE_CHILD, S.ROLE_ADOPTED_CHILD)})
                      ORDER BY seq, id) c
              ))
            ))
            FROM (SELECT * FROM ${S.FAM.name} ORDER BY id) f
          ))
        ) AS tree
    """.trimIndent()
}
