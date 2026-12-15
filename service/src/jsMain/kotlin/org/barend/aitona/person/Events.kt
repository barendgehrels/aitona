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
import org.barend.aitona.importer.COLUMN_IS_WRONG
import org.barend.aitona.importer.COLUMN_USE_IN
import org.barend.aitona.gedcom.GedcomDate
import org.barend.aitona.gedcom.dateAgeToSortDate
import org.barend.aitona.gedcom.gedcomDateToSortDate
import org.barend.aitona.gedcom.parseGedcomDate
import org.barend.aitona.importer.Schema as S
import web.http.Response

/** POST /person/event with core's EventRequest, for a user with EDIT: a new event, or a change of one */
suspend fun handleSaveEvent(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<EventRequest>()
    val db = requireDb(call.env)
    saveEvent(db, request, changeDate(nowIso()), user.id)
    return personResponse(db, request.individual)
}

/** POST /person/event/delete with core's DeleteEventRequest, for a user with EDIT */
suspend fun handleDeleteEvent(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<DeleteEventRequest>()
    val db = requireDb(call.env)
    deleteEvent(db, request, changeDate(nowIso()), user.id)
    return personResponse(db, request.individual)
}

internal fun badRequest(message: String): Nothing = throw ServiceException(ERROR_CODE_GENERAL, message, 400)

private fun conflict(): Nothing =
    throw ServiceException(ERROR_CODE_EDIT_CONFLICT, "The event was changed meanwhile: reload the individual", 409)

/**
 * A date the importer understands ("2 OCT 1822", "ABT 1850", "BET 1850 AND 1860"), or a date
 * phrase between brackets; "15-05-1995" becomes "15 MAY 1995". Null for no date; a 400 otherwise.
 */
internal fun checkedDate(input: String): String? {
    val date = normalizedDate(input)
    if (date.isEmpty()) return null
    if (!isValidDate(date)) badRequest("'$date': ${EditProblem.DATE_INVALID.english}")
    return date
}

/** An age as GEDCOM writes it (42y 3m, CHILD); null for none, a 400 when invalid */
internal fun checkedAge(input: String): String? {
    val age = input.trim()
    if (age.isEmpty()) return null
    if (!isValidAge(age)) badRequest("'$age': ${EditProblem.AGE_INVALID.english}")
    return age
}

/** Who an event or a note belongs to: the individual (family null), or one of their families */
internal data class Owner(val individual: Int, val family: Int?)

internal external interface IdRow {
    val id: Int
}

private external interface DateRow {
    val gcDate: String?
}

private external interface StoredEventRow {
    val code: String?
    val attribute: String?
    val gcTYPE: String?
    val gcDate: String?
    val gcPLAC: String?
    val gcAge: String?
    val gcCAUS: String?
    val HUSB_AGE: String?
    val WIFE_AGE: String?
    val use_in: String?
    val is_wrong: Int?
}

internal suspend fun ids(db: D1Database, sql: String, vararg args: Any?): List<Int> =
    db.prepare(sql).bind(*args).all<IdRow>().await().results.map { it.id }

/** The families in which [individual] is husband or wife; a 404 for an unknown individual */
internal suspend fun partnerFamilies(db: D1Database, individual: Int): List<Int> {
    if (ids(db, "SELECT id FROM ${S.INDI.name} WHERE id = ?", individual).isEmpty()) {
        throw ServiceException(ERROR_CODE_GENERAL, "No such individual", 404)
    }
    return ids(
        db,
        "SELECT DISTINCT fam_id AS id FROM ${S.LINK_INDI_FAM.name} WHERE indi_id = ? AND roletype IN (${S.ROLE_HUSB}, ${S.ROLE_WIFE})",
        individual,
    )
}

/** Who [event] belongs to: [individual] or one of [families]; a 409 when neither (deleted, or of someone else) */
internal suspend fun eventOwnerOf(db: D1Database, event: Int, individual: Int, families: List<Int>): Owner {
    if (ids(db, "SELECT even_id AS id FROM ${S.LINK_INDI_EVEN.name} WHERE indi_id = ? AND even_id = ?", individual, event).isNotEmpty()) {
        return Owner(individual, null)
    }
    val family = ids(db, "SELECT fam_id AS id FROM ${S.LINK_FAM_EVEN.name} WHERE even_id = ?", event).firstOrNull { it in families }
        ?: conflict()
    return Owner(individual, family)
}

internal suspend fun saveEvent(db: D1Database, request: EventRequest, changed: String, userId: Int? = null) {
    val edit = request.event
    val families = partnerFamilies(db, request.individual)
    val id = edit.id
    val family = edit.family
    val owner = when {
        id != null -> eventOwnerOf(db, id, request.individual, families)
        family != null -> if (family in families) Owner(request.individual, family) else conflict()
        else -> Owner(request.individual, null)
    }
    eventProblem(edit, isFamilyEvent = owner.family != null)?.let { badRequest(it.english) }
    val fields = EventFields(
        code = edit.code,
        attribute = edit.attribute.trim().ifEmpty { null },
        type = edit.type.trim().ifEmpty { null },
        date = checkedDate(edit.date),
        place = edit.place.trim().ifEmpty { null },
        age = checkedAge(edit.age),
        cause = edit.cause.trim().ifEmpty { null },
        husbandAge = if (owner.family != null) checkedAge(edit.husbandAge) else null,
        wifeAge = if (owner.family != null) checkedAge(edit.wifeAge) else null,
    )
    // An event with only an age is sorted from the birth date: of the individual, or of the
    // partner whose age a family event has
    val birth = when {
        fields.date != null -> null
        owner.family == null -> if (fields.code != "BIRT") birthDate(db, owner.individual) else null
        else -> partnerRole(fields)?.let { role ->
            ids(db, "SELECT indi_id AS id FROM ${S.LINK_INDI_FAM.name} WHERE fam_id = ? AND roletype = ? ORDER BY id LIMIT 1", owner.family, role)
                .firstOrNull()?.let { birthDate(db, it) }
        }
    }
    val useIn = useInStatement(S.EVEN, id, edit.useIn)
    val history = History(userId, changed)
    val old = id?.let {
        db.prepare("SELECT code, attribute, gcTYPE, gcDate, gcPLAC, gcAge, gcCAUS, HUSB_AGE, WIFE_AGE, $COLUMN_USE_IN, $COLUMN_IS_WRONG FROM ${S.EVEN.name} WHERE id = ?")
            .bind(it).first<StoredEventRow>().await()
    }
    val wrongChanged = edit.wrong != null && edit.wrong != (old?.is_wrong == 1)
    val wrong = if (wrongChanged) wrongStatement(S.EVEN, id, edit.wrong == true) else null
    val historyRow = if (id == null) {
        history.inserted(S.EVEN, eventChanges(null, fields, useIn != null, wrongChanged))
    } else {
        val oldUseIn = old?.use_in?.let { formatUseIn(parseUseIn(it)) }.orEmpty()
        eventChanges(old, fields, edit.useIn != null && formatUseIn(parseUseIn(edit.useIn.orEmpty())) != oldUseIn, wrongChanged)
            ?.let { history.updated(S.EVEN, id, it) }
    }
    val statements = eventStatements(owner, id, fields, birth ?: GedcomDate.NONE, changed) + listOfNotNull(useIn, wrong, historyRow)
    db.batch(statements.map { db.prepare(it.sql).bind(*it.args.toTypedArray()) }.toTypedArray()).await()
}

/** POST /event-types: the EVEN and FACT types of the tree, for the event picker */
suspend fun handleEventTypes(call: Call): Response {
    requirePermission(call, Permission.EDIT)
    return jsonResponse(EventTypesResponse(ownEventTypes(requireDb(call.env))))
}

private external interface OwnTypeRow {
    val code: String
    val gcTYPE: String
}

internal suspend fun ownEventTypes(db: D1Database): List<OwnEventType> = db.prepare(
    "SELECT DISTINCT code, trim(gcTYPE) AS gcTYPE FROM ${S.EVEN.name} " +
        "WHERE code IN ('EVEN', 'FACT') AND trim(coalesce(gcTYPE, '')) <> '' ORDER BY gcTYPE COLLATE NOCASE, code LIMIT ?",
).bind(MAX_OWN_EVENT_TYPES).all<OwnTypeRow>().await().results.map { OwnEventType(it.code, it.gcTYPE) }

/** The birth date of [individual]; null without one */
private suspend fun birthDate(db: D1Database, individual: Int): GedcomDate? = db.prepare(
    "SELECT e.gcDate FROM ${S.LINK_INDI_EVEN.name} l JOIN ${S.EVEN.name} e ON e.id = l.even_id " +
        "WHERE l.indi_id = ? AND e.code = 'BIRT' AND coalesce(e.$COLUMN_IS_WRONG, 0) = 0 ORDER BY e.id LIMIT 1",
).bind(individual).first<DateRow>().await()?.gcDate?.let { parseGedcomDate(it) }

/** Of a family event without a date: the partner whose age sorts it, the husband first */
private fun partnerRole(fields: EventFields): Int? = when {
    fields.age != null -> null
    fields.husbandAge != null -> S.ROLE_HUSB
    fields.wifeAge != null -> S.ROLE_WIFE
    else -> null
}

internal suspend fun deleteEvent(db: D1Database, request: DeleteEventRequest, changed: String, userId: Int? = null) {
    val families = partnerFamilies(db, request.individual)
    val owner = eventOwnerOf(db, request.event, request.individual, families)
    val statements = eventDeleteStatements(owner, request.event, changed) + History(userId, changed).deleted(S.EVEN, request.event)
    db.batch(statements.map { db.prepare(it.sql).bind(*it.args.toTypedArray()) }.toTypedArray()).await()
}

/** The fields of [fields] that differ from [old] (for a new event: those it has) */
private fun eventChanges(old: StoredEventRow?, fields: EventFields, useInChanged: Boolean, wrongChanged: Boolean): String? = changedFields(
    "code" to (old != null && old.code != fields.code),
    "attribute" to (old?.attribute.orNone() != fields.attribute),
    "type" to (old?.gcTYPE.orNone() != fields.type),
    "date" to (old?.gcDate.orNone() != fields.date),
    "place" to (old?.gcPLAC.orNone() != fields.place),
    "age" to (old?.gcAge.orNone() != fields.age),
    "cause" to (old?.gcCAUS.orNone() != fields.cause),
    "husbandAge" to (old?.HUSB_AGE.orNone() != fields.husbandAge),
    "wifeAge" to (old?.WIFE_AGE.orNone() != fields.wifeAge),
    COLUMN_USE_IN to useInChanged,
    "wrong" to wrongChanged,
)

/** The checked fields of an event; null is no value */
internal data class EventFields(
    val code: String,
    val attribute: String?,
    val type: String?,
    val date: String?,
    val place: String?,
    val age: String?,
    val cause: String?,
    /** Of a family event: the ages of the partners at it */
    val husbandAge: String? = null,
    val wifeAge: String? = null,
) {
    /** The age that sorts an event without a date */
    val sortAge: String? get() = age ?: husbandAge ?: wifeAge
}

/** The record an event belongs to, for its change date */
internal fun ownerChange(owner: Owner, changed: String): SqlStatement =
    if (owner.family != null) SqlStatement("UPDATE ${S.FAM.name} SET gcCHAN = ? WHERE id = ?", listOf(changed, owner.family))
    else SqlStatement("UPDATE ${S.INDI.name} SET gcCHAN = ? WHERE id = ?", listOf(changed, owner.individual))

/**
 * Inserts a new event ([id] null) with its link, or updates one. The sort dates are made as the
 * importer makes them. A changed place loses its coordinates, which were those of the old place.
 */
internal fun eventStatements(owner: Owner, id: Int?, fields: EventFields, birth: GedcomDate, changed: String): List<SqlStatement> {
    val sortDate = dateAgeToSortDate(fields.code, fields.date.orEmpty(), fields.sortAge.orEmpty(), false, birth)
    val sortDate2 = fields.date?.let { gedcomDateToSortDate(parseGedcomDate(it)).second }?.ifEmpty { null }
    val values = listOf(
        fields.code, fields.attribute, fields.type, fields.date, fields.place, fields.age, fields.cause,
        fields.husbandAge, fields.wifeAge, sortDate, sortDate2, changed,
    )
    if (id == null) {
        val link = if (owner.family != null) {
            SqlStatement("INSERT INTO ${S.LINK_FAM_EVEN.name} (fam_id, even_id) VALUES (?, (SELECT max(id) FROM ${S.EVEN.name}))", listOf(owner.family))
        } else {
            SqlStatement("INSERT INTO ${S.LINK_INDI_EVEN.name} (indi_id, even_id) VALUES (?, (SELECT max(id) FROM ${S.EVEN.name}))", listOf(owner.individual))
        }
        return listOf(
            SqlStatement(
                "INSERT INTO ${S.EVEN.name} (code, attribute, gcTYPE, gcDate, gcPLAC, gcAge, gcCAUS, HUSB_AGE, WIFE_AGE, sort_date, sort_date2, gcCHAN) " +
                    "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)",
                values,
            ),
            link,
            ownerChange(owner, changed),
        )
    }
    return listOf(
        SqlStatement(
            "UPDATE ${S.EVEN.name} SET " +
                "gcLATI = CASE WHEN gcPLAC IS ? THEN gcLATI ELSE NULL END, " +
                "gcLONG = CASE WHEN gcPLAC IS ? THEN gcLONG ELSE NULL END, " +
                "code = ?, attribute = ?, gcTYPE = ?, gcDate = ?, gcPLAC = ?, gcAge = ?, gcCAUS = ?, HUSB_AGE = ?, WIFE_AGE = ?, " +
                "sort_date = ?, sort_date2 = ?, gcCHAN = ? WHERE id = ?",
            listOf(fields.place, fields.place) + values + id,
        ),
        ownerChange(owner, changed),
    )
}

/**
 * Removes an event by its link: the trigger deletes the event, and the database its citations,
 * addresses and other lines; the inline notes and objects follow
 */
internal fun eventDeleteStatements(owner: Owner, id: Int, changed: String): List<SqlStatement> = listOf(
    SqlStatement("DELETE FROM ${S.LINK_INDI_EVEN.name} WHERE even_id = ?", listOf(id)),
    SqlStatement("DELETE FROM ${S.LINK_FAM_EVEN.name} WHERE even_id = ?", listOf(id)),
) + unusedStatements() + ownerChange(owner, changed)
