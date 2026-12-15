package org.barend.aitona.person

import kotlinx.coroutines.await
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requirePermission
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_GENERAL
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.foundation.serviceJson
import org.barend.aitona.importer.COLUMN_IS_WRONG
import org.barend.aitona.importer.PersonQuery
import org.barend.aitona.importer.Schema as S
import web.http.Response

// Linking individuals who are in the tree already, unlinking, and sorting children (core's
// RelativesInterface). Every change is one batch: the links, the change dates and the history.

/** POST /person/relative/link with core's LinkRelativeRequest, for a user with EDIT */
suspend fun handleLinkRelative(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<LinkRelativeRequest>()
    val db = requireDb(call.env)
    val family = linkRelative(db, request, changeDate(nowIso()), user.id)
    return jsonResponse(familiesResponse(db, request.individual, listOf(family)))
}

/** POST /person/relative/unlink with core's UnlinkRequest, for a user with EDIT */
suspend fun handleUnlink(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<UnlinkRequest>()
    val db = requireDb(call.env)
    val after = unlink(db, request, changeDate(nowIso()), user.id)
    return jsonResponse(
        if (after.goes) familiesResponse(db, request.individual, emptyList(), removed = listOf(after.id))
        else familiesResponse(db, request.individual, listOf(after.id)),
    )
}

/** POST /person/children/sort with core's SortChildrenRequest, for a user with EDIT */
suspend fun handleSortChildren(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<SortChildrenRequest>()
    val db = requireDb(call.env)
    sortChildren(db, request, changeDate(nowIso()), user.id)
    return jsonResponse(familiesResponse(db, request.individual, listOf(request.family)))
}

private external interface PersonJson {
    val person: String?
}

internal suspend fun familiesResponse(db: D1Database, individual: Int, families: List<Int>, removed: List<Int> = emptyList()): FamiliesResponse {
    val json = db.prepare(PersonQuery.SQL).bind(individual).first<PersonJson>().await()?.person
        ?: throw ServiceException(ERROR_CODE_GENERAL, "No such individual", 404)
    return FamiliesResponse(serviceJson.decodeFromString<PersonResponse>(json), families.map { treeFamily(db, it) }, removed)
}

private const val PARTNER_ROLES = "${S.ROLE_HUSB}, ${S.ROLE_WIFE}"
private const val CHILD_ROLES = "${S.ROLE_CHILD}, ${S.ROLE_ADOPTED_CHILD}"

private fun json(ids: List<Int>): String = ids.joinToString(",", "[", "]")

/**
 * Whether one of [parents] is one of [children] or descends from one of them: then linking them as
 * parent and child would make someone their own ancestor. Through all families, adoptions too.
 */
internal suspend fun wouldBeOwnAncestor(db: D1Database, parents: List<Int>, children: List<Int>): Boolean {
    if (parents.isEmpty() || children.isEmpty()) return false
    // UNION (not UNION ALL) stops at someone seen before, also when the tree has a loop already
    val sql = "WITH RECURSIVE d(id) AS (SELECT value FROM json_each(?1) " +
        "UNION SELECT c.indi_id FROM d " +
        "JOIN ${S.LINK_INDI_FAM.name} p ON p.indi_id = d.id AND p.roletype IN ($PARTNER_ROLES) " +
        "JOIN ${S.LINK_INDI_FAM.name} c ON c.fam_id = p.fam_id AND c.roletype IN ($CHILD_ROLES)) " +
        "SELECT id FROM d WHERE id IN (SELECT value FROM json_each(?2)) LIMIT 1"
    return ids(db, sql, json(children), json(parents)).isNotEmpty()
}

private suspend fun partnersOf(db: D1Database, family: Int): List<LinkRow> =
    db.prepare("SELECT indi_id, roletype FROM ${S.LINK_INDI_FAM.name} WHERE fam_id = ? AND roletype IN ($PARTNER_ROLES)")
        .bind(family).all<LinkRow>().await().results.toList()

private suspend fun childrenOf(db: D1Database, family: Int): List<Int> =
    ids(db, "SELECT indi_id AS id FROM ${S.LINK_INDI_FAM.name} WHERE fam_id = ? AND roletype IN ($CHILD_ROLES)", family)

private suspend fun isMember(db: D1Database, family: Int, individual: Int): Boolean =
    ids(db, "SELECT id FROM ${S.LINK_INDI_FAM.name} WHERE fam_id = ? AND indi_id = ?", family, individual).isNotEmpty()

/** The families in which [individual] is a natural child */
private suspend fun birthFamilies(db: D1Database, individual: Int): List<Int> =
    ids(db, "SELECT fam_id AS id FROM ${S.LINK_INDI_FAM.name} WHERE indi_id = ? AND roletype = ${S.ROLE_CHILD} ORDER BY id", individual)

private suspend fun sexOf(db: D1Database, individual: Int): String? =
    db.prepare("SELECT gcSEX FROM ${S.INDI.name} WHERE id = ?").bind(individual).first<SexRow>().await()?.gcSEX

private fun refuseIfOwnAncestor(isOwnAncestor: Boolean) {
    if (isOwnAncestor) conflict("That would make someone their own ancestor")
}

/** Links [LinkRelativeRequest.other] as the request says, in one transaction; the family they are in now */
internal suspend fun linkRelative(db: D1Database, request: LinkRelativeRequest, changed: String, userId: Int? = null): Int {
    val individual = request.individual
    val other = request.other
    if (other == individual) badRequest("Someone cannot be their own relative")
    if (request.family != null && request.kind == RelativeKind.SIBLING) badRequest("A brother or sister goes in the family of birth")
    val families = partnerFamilies(db, individual) // 404s for unknown individuals
    val otherFamilies = partnerFamilies(db, other)
    val ownSex = sexOf(db, individual)
    val otherSex = sexOf(db, other)
    val childFamily = birthFamilies(db, individual).firstOrNull()

    val newFamily = nextId(db, S.FAM.name)
    var family = newFamily
    var isNewFamily = true
    val statements = mutableListOf<SqlStatement>()

    fun join(chosen: Int) {
        family = chosen
        isNewFamily = false
    }

    when (request.kind) {
        RelativeKind.FATHER, RelativeKind.MOTHER -> {
            val role = if (request.kind == RelativeKind.FATHER) S.ROLE_HUSB else S.ROLE_WIFE
            val wrongSex = if (role == S.ROLE_HUSB) "F" else "M"
            if (otherSex == wrongSex) conflict(if (role == S.ROLE_HUSB) "A father cannot be female" else "A mother cannot be male")
            val chosen = request.family
            if (chosen != null) {
                // The individual becomes a child in one of the other's families
                if (chosen !in otherFamilies) conflict("The family was changed meanwhile: reload the individual")
                if (isMember(db, chosen, individual)) conflict("They are in that family already")
                if (childFamily != null) conflict("The individual is a child in another family: unlink them from it first")
                refuseIfOwnAncestor(wouldBeOwnAncestor(db, partnersOf(db, chosen).map { it.indi_id }, listOf(individual)))
                join(chosen)
                statements += link(individual, family, nextChildSeq(db, family), S.ROLE_CHILD)
            } else {
                refuseIfOwnAncestor(wouldBeOwnAncestor(db, listOf(other), listOf(individual)))
                if (childFamily != null) {
                    val known = partnersOf(db, childFamily)
                    if (known.any { it.roletype == role }) conflict(if (role == S.ROLE_HUSB) "The father is known already" else "The mother is known already")
                    if (known.any { it.indi_id == other }) conflict("They are in that family already")
                    // Brothers and sisters get the parent too
                    refuseIfOwnAncestor(wouldBeOwnAncestor(db, listOf(other), childrenOf(db, childFamily)))
                    join(childFamily)
                } else {
                    statements += link(individual, family, 1, S.ROLE_CHILD)
                }
                statements += link(other, family, 0, role)
            }
        }
        RelativeKind.PARTNER -> {
            if (families.any { it in otherFamilies }) conflict("They are partners already")
            val chosen = request.family
            if (chosen != null) {
                if (chosen !in families) conflict("The family was changed meanwhile: reload the individual")
                val partners = partnersOf(db, chosen)
                if (partners.any { it.indi_id != individual }) conflict("That family has a partner already")
                if (isMember(db, chosen, other)) conflict("They are in that family already")
                // The children of the family get the partner as parent
                refuseIfOwnAncestor(wouldBeOwnAncestor(db, listOf(other), childrenOf(db, chosen)))
                val ownRole = partners.firstOrNull { it.indi_id == individual }?.roletype ?: partnerRole(ownSex, otherSex = otherSex)
                join(chosen)
                statements += link(other, family, 0, otherPartnerRole(ownRole, ownSex, otherSex))
            } else {
                val ownRole = partnerRole(ownSex, otherSex = otherSex)
                statements += link(individual, family, 0, ownRole)
                statements += link(other, family, 0, otherPartnerRole(ownRole, ownSex, otherSex))
            }
        }
        RelativeKind.CHILD, RelativeKind.SIBLING -> {
            if (birthFamilies(db, other).isNotEmpty()) conflict("They are a child in another family: unlink them from it first")
            val chosen = if (request.kind == RelativeKind.CHILD) request.family else childFamily
            if (chosen != null) {
                if (request.kind == RelativeKind.CHILD && chosen !in families) conflict("The family was changed meanwhile: reload the individual")
                if (isMember(db, chosen, other)) conflict("They are in that family already")
                refuseIfOwnAncestor(wouldBeOwnAncestor(db, partnersOf(db, chosen).map { it.indi_id }, listOf(other)))
                join(chosen)
                statements += link(other, family, nextChildSeq(db, family), S.ROLE_CHILD)
            } else if (request.kind == RelativeKind.CHILD) {
                refuseIfOwnAncestor(wouldBeOwnAncestor(db, listOf(individual), listOf(other)))
                statements += link(individual, family, 0, partnerRole(ownSex))
                statements += link(other, family, 1, S.ROLE_CHILD)
            } else {
                // Brother and sister in a new family without parents
                statements += link(individual, family, 1, S.ROLE_CHILD)
                statements += link(other, family, 2, S.ROLE_CHILD)
            }
        }
    }

    val history = History(userId, changed)
    val familyStatements = if (isNewFamily) {
        listOf(
            SqlStatement("INSERT INTO ${S.FAM.name} (id, xref_id, gcCHAN) VALUES (?, ?, ?)", listOf(family, newXref(db, S.FAM.name, "F", family), changed)),
            history.inserted(S.FAM, family, "${request.kind.name.lowercase()} $other of $individual"),
        )
    } else {
        listOf(
            SqlStatement("UPDATE ${S.FAM.name} SET gcCHAN = ? WHERE id = ?", listOf(changed, family)),
            history.updated(S.FAM, family, "members: ${request.kind.name.lowercase()} $other of $individual"),
        )
    }
    // The family first: the links refer to it
    val all = familyStatements.take(1) + statements + familyStatements.drop(1) + changeOf(listOf(individual, other), changed)
    run(db, all)
    return family
}

private fun changeOf(individuals: List<Int>, changed: String): List<SqlStatement> =
    individuals.distinct().map { SqlStatement("UPDATE ${S.INDI.name} SET gcCHAN = ? WHERE id = ?", listOf(changed, it)) }

/** Takes the individual out of the family; the family goes when it would be (nearly) empty, as with a delete */
internal suspend fun unlink(db: D1Database, request: UnlinkRequest, changed: String, userId: Int? = null): FamilyAfter {
    val individual = request.individual
    partnerFamilies(db, individual) // a 404 for an unknown individual
    if (!isMember(db, request.family, individual)) conflict("The family was changed meanwhile: reload the individual")
    val after = familyAfter(db, request.family, individual)
    val history = History(userId, changed)
    val statements = mutableListOf(
        SqlStatement("DELETE FROM ${S.LINK_INDI_FAM.name} WHERE fam_id = ? AND indi_id = ?", listOf(request.family, individual)),
    )
    if (after.goes) {
        statements += SqlStatement("DELETE FROM ${S.FAM.name} WHERE id = ?", listOf(request.family))
        statements += unusedStatements()
        statements += history.deleted(S.FAM, request.family, "unlinked $individual")
    } else {
        statements += SqlStatement("UPDATE ${S.FAM.name} SET gcCHAN = ? WHERE id = ?", listOf(changed, request.family))
        statements += history.updated(S.FAM, request.family, "members: unlinked $individual")
    }
    // Who is left of a family that went: their record changed too
    statements += changeOf(listOf(individual) + if (after.goes) after.members.map { it.indi_id } else emptyList(), changed)
    run(db, statements)
    return after
}

private external interface ChildBirthRow {
    val id: Int
    val sort_date: String?
}

/** The children of the family by birth date (else christening or baptism); those without one keep their order, after them */
internal suspend fun sortChildren(db: D1Database, request: SortChildrenRequest, changed: String, userId: Int? = null) {
    val families = partnerFamilies(db, request.individual)
    if (request.family !in families) conflict("The family was changed meanwhile: reload the individual")
    val birth = "SELECT e.sort_date FROM ${S.LINK_INDI_EVEN.name} le JOIN ${S.EVEN.name} e ON e.id = le.even_id " +
        "WHERE le.indi_id = l.indi_id AND e.code IN ('BIRT', 'CHR', 'BAPM') AND coalesce(e.sort_date, '') <> '' AND coalesce(e.$COLUMN_IS_WRONG, 0) = 0 " +
        "ORDER BY CASE e.code WHEN 'BIRT' THEN 0 ELSE 1 END, e.id LIMIT 1"
    val children = db.prepare(
        "SELECT l.id, ($birth) AS sort_date FROM ${S.LINK_INDI_FAM.name} l " +
            "WHERE l.fam_id = ? AND l.roletype IN ($CHILD_ROLES) ORDER BY l.seq, l.id",
    ).bind(request.family).all<ChildBirthRow>().await().results.toList()
    // sortedBy is stable: the same date, or none, keeps the order
    val sorted = children.sortedWith(compareBy({ it.sort_date == null }, { it.sort_date.orEmpty() }))
    if (sorted.map { it.id } == children.map { it.id }) return
    val statements = sorted.mapIndexed { index, link ->
        SqlStatement("UPDATE ${S.LINK_INDI_FAM.name} SET seq = ? WHERE id = ?", listOf(index + 1, link.id))
    } + SqlStatement("UPDATE ${S.FAM.name} SET gcCHAN = ? WHERE id = ?", listOf(changed, request.family)) +
        History(userId, changed).updated(S.FAM, request.family, "order of children")
    run(db, statements)
}

private suspend fun run(db: D1Database, statements: List<SqlStatement>) {
    db.batch(statements.map { db.prepare(it.sql).bind(*it.args.toTypedArray()) }.toTypedArray()).await()
}
