package org.barend.aitona.person

import kotlinx.coroutines.await
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requirePermission
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.jsonResponse
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.tree.TreeChild
import org.barend.aitona.tree.TreeFamily
import org.barend.aitona.importer.Schema as S
import web.http.Response

/** POST /person/delete with core's DeleteIndividualRequest, for a user with EDIT: a preview, or the delete */
suspend fun handleDeleteIndividual(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<DeleteIndividualRequest>()
    val db = requireDb(call.env)
    return jsonResponse(deleteIndividual(db, request, changeDate(nowIso()), user.id))
}

private external interface CountRow {
    val n: Int
}

internal external interface MemberRow {
    val fam_id: Int
    val indi_id: Int
    val roletype: Int
}

private suspend fun count(db: D1Database, sql: String, vararg args: Any?): Int =
    db.prepare(sql).bind(*args).first<CountRow>().await()?.n ?: 0

/** A family of the individual, as it is without them */
internal class FamilyAfter(val id: Int, val members: List<MemberRow>, val hasOwnData: Boolean) {
    /** At most one member left and nothing of its own, or nobody left at all */
    val goes: Boolean get() = members.isEmpty() || (members.size <= 1 && !hasOwnData)

    fun tree() = TreeFamily(
        id,
        husband = members.firstOrNull { it.roletype == S.ROLE_HUSB }?.indi_id,
        wife = members.firstOrNull { it.roletype == S.ROLE_WIFE }?.indi_id,
        children = members.filter { it.roletype == S.ROLE_CHILD || it.roletype == S.ROLE_ADOPTED_CHILD }
            .map { TreeChild(it.indi_id, adopted = it.roletype == S.ROLE_ADOPTED_CHILD) },
    )
}

private suspend fun familiesAfter(db: D1Database, individual: Int): List<FamilyAfter> {
    val families = ids(db, "SELECT DISTINCT fam_id AS id FROM ${S.LINK_INDI_FAM.name} WHERE indi_id = ? ORDER BY fam_id", individual)
    return families.map { familyAfter(db, it, individual) }
}

/** [family] as it is without [individual] */
internal suspend fun familyAfter(db: D1Database, family: Int, individual: Int): FamilyAfter {
    val members = db.prepare(
        "SELECT fam_id, indi_id, roletype FROM ${S.LINK_INDI_FAM.name} WHERE fam_id = ? AND indi_id <> ? ORDER BY seq, id",
    ).bind(family, individual).all<MemberRow>().await().results.toList()
    val ownData = listOf(S.LINK_FAM_EVEN, S.LINK_FAM_NOTE, S.LINK_FAM_CIT, S.LINK_FAM_OBJE, S.LINK_FAM_REFN)
        .any { count(db, "SELECT count(*) AS n FROM ${it.name} WHERE fam_id = ?", family) > 0 }
    return FamilyAfter(family, members, ownData)
}

private fun historyOfDelete(history: History, individual: Int, removed: List<Int>, kept: List<Int>): List<SqlStatement> =
    listOf(history.deleted(S.INDI, individual)) + removed.map { history.deleted(S.FAM, it) } + kept.map { history.updated(S.FAM, it, "members") }

/** A preview of what goes with the individual, or the delete itself in one transaction */
internal suspend fun deleteIndividual(db: D1Database, request: DeleteIndividualRequest, changed: String, userId: Int? = null): DeleteIndividualResponse {
    val individual = request.individual
    partnerFamilies(db, individual) // a 404 for an unknown individual
    val events = ids(db, "SELECT even_id AS id FROM ${S.LINK_INDI_EVEN.name} WHERE indi_id = ?", individual)
    val families = familiesAfter(db, individual)
    val (removed, kept) = families.partition { it.goes }
    val citations = count(db, "SELECT count(*) AS n FROM ${S.LINK_INDI_CIT.name} WHERE indi_id = ?", individual) +
        count(db, "SELECT count(*) AS n FROM ${S.LINK_NAME_CIT.name} WHERE name_id IN (SELECT id FROM ${S.NAME.name} WHERE indi_id = ?)", individual) +
        count(db, "SELECT count(*) AS n FROM ${S.LINK_EVEN_CIT.name} WHERE even_id IN (SELECT even_id FROM ${S.LINK_INDI_EVEN.name} WHERE indi_id = ?)", individual)
    val response = DeleteIndividualResponse(
        individual,
        deleted = !request.preview,
        names = count(db, "SELECT count(*) AS n FROM ${S.NAME.name} WHERE indi_id = ?", individual),
        events = events.size,
        notes = count(db, "SELECT count(*) AS n FROM ${S.LINK_INDI_NOTE.name} WHERE indi_id = ?", individual),
        media = count(db, "SELECT count(*) AS n FROM ${S.LINK_INDI_OBJE.name} WHERE indi_id = ?", individual),
        citations = citations,
        removedFamilies = removed.map { it.id },
        keptFamilies = kept.map { it.tree() },
    )
    if (request.preview) return response

    // The database deletes what belongs to them (docs/SCHEMA.md)
    val (removedFamilies, args) = idsQuery(removed.map { it.id })
    val statements = listOf(
        SqlStatement("DELETE FROM ${S.INDI.name} WHERE id = ?", listOf(individual)),
        SqlStatement("DELETE FROM ${S.FAM.name} WHERE id IN ($removedFamilies)", args),
    ) + unusedStatements() +
        kept.map { SqlStatement("UPDATE ${S.FAM.name} SET gcCHAN = ? WHERE id = ?", listOf(changed, it.id)) } +
        // Who is left of a family that went: their record changed
        removed.flatMap { family -> family.members.map { SqlStatement("UPDATE ${S.INDI.name} SET gcCHAN = ? WHERE id = ?", listOf(changed, it.indi_id)) } } +
        historyOfDelete(History(userId, changed), individual, removed.map { it.id }, kept.map { it.id })
    db.batch(statements.map { db.prepare(it.sql).bind(*it.args.toTypedArray()) }.toTypedArray()).await()
    return response
}
