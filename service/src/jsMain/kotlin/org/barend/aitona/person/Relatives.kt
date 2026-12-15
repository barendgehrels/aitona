package org.barend.aitona.person

import kotlinx.coroutines.await
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requirePermission
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_EDIT_CONFLICT
import org.barend.aitona.foundation.ERROR_CODE_GENERAL
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.foundation.serviceJson
import org.barend.aitona.gedcom.GedcomDate
import org.barend.aitona.importer.PersonQuery
import org.barend.aitona.tree.TreeChild
import org.barend.aitona.tree.TreeEvent
import org.barend.aitona.tree.TreeFamily
import org.barend.aitona.tree.TreeIndividual
import org.barend.aitona.importer.Schema as S
import web.http.Response

/** POST /person/relative with core's AddRelativeRequest, for a user with EDIT: a new individual, related */
suspend fun handleAddRelative(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<AddRelativeRequest>()
    val db = requireDb(call.env)
    val added = addRelative(db, request, changeDate(nowIso()), user.id)
    return jsonResponse(relativeResponse(db, request.individual, added))
}

/** The ids of what [addRelative] made: the new individual and their family */
internal data class AddedRelative(val individual: Int, val family: Int)

internal fun conflict(message: String): Nothing = throw ServiceException(ERROR_CODE_EDIT_CONFLICT, message, 409)

private external interface MaxRow {
    val n: Int?
}

internal external interface SexRow {
    val gcSEX: String?
}

internal external interface LinkRow {
    val indi_id: Int
    val roletype: Int
}

/** The id a new row of [table] gets: never one handed out before (sqlite_sequence), also of a row deleted since */
internal suspend fun nextId(db: D1Database, table: String): Int =
    (db.prepare("SELECT max(coalesce((SELECT max(id) FROM $table), 0), coalesce((SELECT seq FROM sqlite_sequence WHERE name = ?), 0)) AS n")
        .bind(table).first<MaxRow>().await()?.n ?: 0) + 1

/** The next place of a child in [family] */
internal suspend fun nextChildSeq(db: D1Database, family: Int): Int =
    (db.prepare("SELECT max(seq) AS n FROM ${S.LINK_INDI_FAM.name} WHERE fam_id = ? AND roletype IN (${S.ROLE_CHILD}, ${S.ROLE_ADOPTED_CHILD})")
        .bind(family).first<MaxRow>().await()?.n ?: 0) + 1

/** "@I12@" for record 12, as the additions import makes them; null when that one is taken (the export makes one) */
internal suspend fun newXref(db: D1Database, table: String, prefix: String, id: Int): String? {
    val xref = "@$prefix$id@"
    val taken = ids(db, "SELECT id FROM $table WHERE xref_id = ?", xref).isNotEmpty()
    return xref.takeUnless { taken }
}

/** The role of a partner of [sex]; a partner of unknown sex is husband unless the other one is */
internal fun partnerRole(sex: String?, otherSex: String? = null): Int = when {
    sex == "F" -> S.ROLE_WIFE
    sex == "M" -> S.ROLE_HUSB
    otherSex == "M" -> S.ROLE_WIFE
    else -> S.ROLE_HUSB
}

/**
 * The role of the other partner of a family whose first partner has [ownRole]: the opposite one,
 * except for a couple of one sex, who are husband and husband, or wife and wife.
 */
internal fun otherPartnerRole(ownRole: Int, ownSex: String?, otherSex: String?): Int = when {
    ownSex in SAME_SEX_PARTNERS && ownSex == otherSex -> ownRole
    ownRole == S.ROLE_HUSB -> S.ROLE_WIFE
    else -> S.ROLE_HUSB
}

private val SAME_SEX_PARTNERS = setOf("M", "F")

internal fun link(individual: Int, family: Int, seq: Int, role: Int) = SqlStatement(
    "INSERT INTO ${S.LINK_INDI_FAM.name} (indi_id, fam_id, seq, roletype) VALUES (?, ?, ?, ?)",
    listOf(individual, family, seq, role),
)

/**
 * Adds a new individual related to [AddRelativeRequest.individual] as the request says (see core's
 * RelativesInterface), in one transaction: the individual with their name, birth and death, the
 * family when it is new, and the links.
 */
internal suspend fun addRelative(db: D1Database, request: AddRelativeRequest, changed: String, userId: Int? = null): AddedRelative {
    relativeProblem(request)?.let { badRequest(it.english) }
    val individual = request.individual
    val families = partnerFamilies(db, individual) // a 404 for an unknown individual
    val sex = relativeSex(request.kind, request.sex)
    val birthDate = checkedDate(request.birthDate)
    val deathDate = checkedDate(request.deathDate)
    val ownSex = db.prepare("SELECT gcSEX FROM ${S.INDI.name} WHERE id = ?").bind(individual).first<SexRow>().await()?.gcSEX
    // The family in which the individual is a natural child, the first one
    val childFamily = ids(
        db,
        "SELECT fam_id AS id FROM ${S.LINK_INDI_FAM.name} WHERE indi_id = ? AND roletype = ${S.ROLE_CHILD} ORDER BY id LIMIT 1",
        individual,
    ).firstOrNull()

    val added = nextId(db, S.INDI.name)
    val newFamily = nextId(db, S.FAM.name)
    val statements = mutableListOf<SqlStatement>()
    var family = newFamily
    var isNewFamily = true

    when (request.kind) {
        RelativeKind.FATHER, RelativeKind.MOTHER -> {
            val role = if (request.kind == RelativeKind.FATHER) S.ROLE_HUSB else S.ROLE_WIFE
            if (childFamily != null) {
                val known = ids(db, "SELECT indi_id AS id FROM ${S.LINK_INDI_FAM.name} WHERE fam_id = ? AND roletype = ?", childFamily, role)
                if (known.isNotEmpty()) conflict(if (role == S.ROLE_HUSB) "The father is known already" else "The mother is known already")
                family = childFamily
                isNewFamily = false
            } else {
                statements += link(individual, family, 1, S.ROLE_CHILD)
            }
            statements += link(added, family, 0, role)
        }
        RelativeKind.PARTNER -> {
            val chosen = request.family
            if (chosen != null) {
                if (chosen !in families) conflict("The family was changed meanwhile: reload the individual")
                val partners = db.prepare(
                    "SELECT indi_id, roletype FROM ${S.LINK_INDI_FAM.name} WHERE fam_id = ? AND roletype IN (${S.ROLE_HUSB}, ${S.ROLE_WIFE})",
                ).bind(chosen).all<LinkRow>().await().results.toList()
                if (partners.any { it.indi_id != individual }) conflict("That family has a partner already")
                val ownRole = partners.firstOrNull { it.indi_id == individual }?.roletype ?: partnerRole(ownSex, otherSex = sex)
                family = chosen
                isNewFamily = false
                statements += link(added, family, 0, otherPartnerRole(ownRole, ownSex, sex))
            } else {
                val ownRole = partnerRole(ownSex, otherSex = sex)
                statements += link(individual, family, 0, ownRole)
                statements += link(added, family, 0, otherPartnerRole(ownRole, ownSex, sex))
            }
        }
        RelativeKind.CHILD -> {
            val chosen = request.family
            if (chosen != null) {
                if (chosen !in families) conflict("The family was changed meanwhile: reload the individual")
                family = chosen
                isNewFamily = false
                statements += link(added, family, nextChildSeq(db, family), S.ROLE_CHILD)
            } else {
                statements += link(individual, family, 0, partnerRole(ownSex))
                statements += link(added, family, 1, S.ROLE_CHILD)
            }
        }
        RelativeKind.SIBLING -> {
            if (childFamily != null) {
                family = childFamily
                isNewFamily = false
                statements += link(added, family, nextChildSeq(db, family), S.ROLE_CHILD)
            } else {
                statements += link(individual, family, 1, S.ROLE_CHILD)
                statements += link(added, family, 2, S.ROLE_CHILD)
            }
        }
    }

    val parts = NameEdit(given = request.given, surname = request.surname).parts()
    val record = listOf(
        SqlStatement(
            "INSERT INTO ${S.INDI.name} (id, xref_id, gcSEX, gcCHAN) VALUES (?, ?, ?, ?)",
            listOf(added, newXref(db, S.INDI.name, "I", added), sex, changed),
        ),
        SqlStatement(
            "INSERT INTO ${S.NAME.name} (indi_id, code, seq, gcName, gcGIVN, gcSURN, searchname, gcCHAN) VALUES (?, 'NAME', 1, ?, ?, ?, ?, ?)",
            listOf(added, parts.gedcom(), parts.given, parts.surname, parts.plain(), changed),
        ),
        if (isNewFamily) {
            SqlStatement(
                "INSERT INTO ${S.FAM.name} (id, xref_id, gcCHAN) VALUES (?, ?, ?)",
                listOf(family, newXref(db, S.FAM.name, "F", family), changed),
            )
        } else {
            SqlStatement("UPDATE ${S.FAM.name} SET gcCHAN = ? WHERE id = ?", listOf(changed, family))
        },
    )
    val history = History(userId, changed)
    val recordHistory = listOf(
        // "father of 12": what the new individual is of the one they were added to
        history.inserted(S.INDI, added, "${request.kind.name.lowercase()} of $individual"),
        if (isNewFamily) history.inserted(S.FAM, family, null) else history.updated(S.FAM, family, "members"),
    )
    val owner = Owner(added, null)
    val birthPlace = request.birthPlace.trim().ifEmpty { null }
    val deathPlace = request.deathPlace.trim().ifEmpty { null }
    val events = buildList {
        if (birthDate != null || birthPlace != null) {
            addAll(eventStatements(owner, null, EventFields("BIRT", null, null, birthDate, birthPlace, null, null), GedcomDate.NONE, changed))
            add(history.inserted(S.EVEN, changedFields("code" to true, "date" to (birthDate != null), "place" to (birthPlace != null))))
        }
        if (deathDate != null || deathPlace != null) {
            addAll(eventStatements(owner, null, EventFields("DEAT", null, null, deathDate, deathPlace, null, null), GedcomDate.NONE, changed))
            add(history.inserted(S.EVEN, changedFields("code" to true, "date" to (deathDate != null), "place" to (deathPlace != null))))
        }
    }
    val all = record + statements + recordHistory + events +
        SqlStatement("UPDATE ${S.INDI.name} SET gcCHAN = ? WHERE id = ?", listOf(changed, individual))
    db.batch(all.map { db.prepare(it.sql).bind(*it.args.toTypedArray()) }.toTypedArray()).await()
    return AddedRelative(added, family)
}

private external interface PersonJsonRow {
    val person: String?
}

private external interface EventRow {
    val gcDate: String?
    val sort_date: String?
    val gcPLAC: String?
}

private external interface NameRow {
    val searchname: String?
    val gcSURN: String?
}

private suspend fun firstEvent(db: D1Database, individual: Int, code: String): TreeEvent? =
    db.prepare(
        "SELECT e.gcDate, e.sort_date, e.gcPLAC FROM ${S.LINK_INDI_EVEN.name} l JOIN ${S.EVEN.name} e ON e.id = l.even_id " +
            "WHERE l.indi_id = ? AND e.code = ? ORDER BY e.id LIMIT 1",
    ).bind(individual, code).first<EventRow>().await()?.let { TreeEvent(it.gcDate, it.sort_date, it.gcPLAC) }

/** The shown individual anew, and the new one and their family as the tree index has them */
internal suspend fun relativeResponse(db: D1Database, individual: Int, added: AddedRelative): AddRelativeResponse {
    val json = db.prepare(PersonQuery.SQL).bind(individual).first<PersonJsonRow>().await()?.person
        ?: throw ServiceException(ERROR_CODE_GENERAL, "No such individual", 404)
    val name = db.prepare("SELECT searchname, gcSURN FROM ${S.NAME.name} WHERE indi_id = ? ORDER BY seq, id LIMIT 1")
        .bind(added.individual).first<NameRow>().await()
    val sex = db.prepare("SELECT gcSEX FROM ${S.INDI.name} WHERE id = ?").bind(added.individual).first<SexRow>().await()?.gcSEX
    return AddRelativeResponse(
        person = serviceJson.decodeFromString<PersonResponse>(json),
        added = TreeIndividual(
            added.individual, name?.searchname, name?.gcSURN, sex,
            birth = firstEvent(db, added.individual, "BIRT"), death = firstEvent(db, added.individual, "DEAT"),
        ),
        family = treeFamily(db, added.family),
    )
}

/** [family] as the tree index has it */
internal suspend fun treeFamily(db: D1Database, family: Int): TreeFamily {
    val links = db.prepare("SELECT indi_id, roletype FROM ${S.LINK_INDI_FAM.name} WHERE fam_id = ? ORDER BY seq, id")
        .bind(family).all<LinkRow>().await().results.toList()
    return TreeFamily(
        family,
        husband = links.firstOrNull { it.roletype == S.ROLE_HUSB }?.indi_id,
        wife = links.firstOrNull { it.roletype == S.ROLE_WIFE }?.indi_id,
        children = links.filter { it.roletype == S.ROLE_CHILD || it.roletype == S.ROLE_ADOPTED_CHILD }
            .map { TreeChild(it.indi_id, adopted = it.roletype == S.ROLE_ADOPTED_CHILD) },
    )
}
