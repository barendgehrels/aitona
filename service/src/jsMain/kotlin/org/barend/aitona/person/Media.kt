package org.barend.aitona.person

import kotlinx.coroutines.await
import org.barend.aitona.account.Permission
import org.barend.aitona.account.requirePermission
import org.barend.aitona.account.requireUploader
import org.barend.aitona.cloudflare.D1Database
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_EDIT_CONFLICT
import org.barend.aitona.foundation.ERROR_CODE_PERMISSION
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.decodeBody
import org.barend.aitona.foundation.nowIso
import org.barend.aitona.foundation.requireDb
import org.barend.aitona.foundation.requireWithinCallerLimit
import org.barend.aitona.importer.PersonQuery
import org.barend.aitona.importer.Schema as S
import org.barend.aitona.media.readMediaBody
import org.barend.aitona.media.storeMedia
import web.http.Response

private external interface FileRow {
    val file: String
}

/**
 * POST /person/media?individual=..&name=..&title=..: a new file for the individual, the bytes as
 * the body; for a user with EDIT and UPLOAD_MEDIA, also with an upload token (a script). The same file uploaded before (by its sha256) is
 * not stored again: the new link refers to it.
 */
suspend fun handleAddMedia(call: Call): Response {
    val user = requireUploader(call, Permission.EDIT, Permission.UPLOAD_MEDIA)
    requireWithinCallerLimit(call, call.env.UPLOAD_LIMITER, "UPLOAD_LIMITER", "upload")
    val parameters = call.url.searchParams
    val individual = parameters.get(MEDIA_INDIVIDUAL_PARAMETER)?.toIntOrNull() ?: badRequest("Missing individual")
    val name = parameters.get(MEDIA_NAME_PARAMETER)?.takeIf { it.isNotBlank() } ?: badRequest("Missing name")
    val title = checkedTitle(parameters.get(MEDIA_TITLE_PARAMETER).orEmpty())
    val date = checkedDate(parameters.get(MEDIA_DATE_PARAMETER).orEmpty())
    val db = requireDb(call.env)
    partnerFamilies(db, individual) // a 404 for an unknown individual, before anything is stored

    val upload = readMediaBody(call, name)
    val stored = db.prepare("SELECT file FROM ${S.MEDIA.name} WHERE sha256 = ? ORDER BY id LIMIT 1")
        .bind(upload.sha256).first<FileRow>().await()?.file
    // Also for bytes stored before: storeMedia puts back what is missing in R2, and does nothing else
    val file = (stored ?: uploadedMediaPath(upload.sha256, name)).also { storeMedia(call, it, upload) }
    addMedia(db, individual, file, mediaForm(name), title, date, changeDate(nowIso()), user.id)
    return personResponse(db, individual)
}

/** POST /person/media/change with core's ChangeMediaRequest, for a user with EDIT: another title */
suspend fun handleChangeMedia(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<ChangeMediaRequest>()
    val db = requireDb(call.env)
    changeMedia(db, request, changeDate(nowIso()), user.id)
    return personResponse(db, request.individual)
}

/** POST /person/media/delete with core's DeleteMediaRequest, for a user with EDIT */
suspend fun handleDeleteMedia(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<DeleteMediaRequest>()
    val db = requireDb(call.env)
    deleteMedia(db, request, changeDate(nowIso()), user.id)
    return personResponse(db, request.individual)
}

/** POST /person/media/arrow with core's MediaArrowRequest, for a user with EDIT */
suspend fun handleMediaArrow(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<MediaArrowRequest>()
    val db = requireDb(call.env)
    setArrow(db, request, History(user.id, changeDate(nowIso())))
    return personResponse(db, request.individual)
}

/** POST /person/media/person with core's MediaPersonRequest, for a user with EDIT */
suspend fun handleMediaPerson(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<MediaPersonRequest>()
    val db = requireDb(call.env)
    linkMediaPerson(db, request, changeDate(nowIso()), user.id)
    return personResponse(db, request.individual)
}

/** POST /person/media/portrait with core's MediaPortraitRequest, for a user with EDIT */
suspend fun handleMediaPortrait(call: Call): Response {
    val user = requirePermission(call, Permission.EDIT)
    val request = call.decodeBody<MediaPortraitRequest>()
    val db = requireDb(call.env)
    setPortrait(db, request, changeDate(nowIso()), user.id)
    return personResponse(db, request.individual)
}

private fun checkedTitle(title: String): String? {
    val trimmed = title.trim()
    if (trimmed.length > MAX_MEDIA_TITLE_LENGTH) badRequest("A title can have at most $MAX_MEDIA_TITLE_LENGTH characters")
    return trimmed.ifEmpty { null }
}

private suspend fun run(db: D1Database, statements: List<SqlStatement>) {
    db.batch(statements.map { db.prepare(it.sql).bind(*it.args.toTypedArray()) }.toTypedArray()).await()
}

/** The detail of a link's history row: "link to individual 12" */
private fun linkTo(individual: Int) = "link to individual $individual"

/** A 409 when [media] is not linked to [individual] (removed meanwhile, or of someone else) */
private suspend fun requireMediaOf(db: D1Database, individual: Int, media: Int) {
    partnerFamilies(db, individual)
    if (ids(db, "SELECT obje_id AS id FROM ${S.LINK_INDI_OBJE.name} WHERE indi_id = ? AND obje_id = ?", individual, media).isEmpty()) {
        throw ServiceException(ERROR_CODE_EDIT_CONFLICT, "The image was changed meanwhile: reload the individual", 409)
    }
}

/** Links the stored [file] to [individual], as a new multimedia object */
internal suspend fun addMedia(
    db: D1Database,
    individual: Int,
    file: String,
    form: String?,
    title: String?,
    date: String?,
    changed: String,
    userId: Int? = null,
) {
    val owner = Owner(individual, null)
    val history = History(userId, changed)
    run(
        db,
        listOf(
            SqlStatement(
                "INSERT INTO ${S.OBJE.name} (gcFILE, gcFORM, gcTITL, gcDate, gcCHAN) VALUES (?, ?, ?, ?, ?)",
                listOf(file, form, title, date, changed),
            ),
            SqlStatement(
                "INSERT INTO ${S.LINK_INDI_OBJE.name} (indi_id, obje_id) VALUES (?, (SELECT max(id) FROM ${S.OBJE.name}))",
                listOf(individual),
            ),
            ownerChange(owner, changed),
            history.inserted(S.OBJE, changedFields("file" to true, "title" to (title != null), "date" to (date != null), linkTo(individual) to true)),
        ),
    )
}

internal suspend fun changeMedia(db: D1Database, request: ChangeMediaRequest, changed: String, userId: Int? = null) {
    val title = checkedTitle(request.title)
    val date = checkedDate(request.date.orEmpty())
    requireMediaOf(db, request.individual, request.media)
    run(
        db,
        listOf(
            SqlStatement(
                "UPDATE ${S.OBJE.name} SET gcTITL = ?, gcDate = ?, gcCHAN = ? WHERE id = ?",
                listOf(title, date, changed, request.media),
            ),
            ownerChange(Owner(request.individual, null), changed),
            History(userId, changed).updated(S.OBJE, request.media, "title, date"),
        ),
    )
}

internal suspend fun deleteMedia(db: D1Database, request: DeleteMediaRequest, changed: String, userId: Int? = null) {
    requireMediaOf(db, request.individual, request.media)
    run(db, mediaUnlinkStatements(Owner(request.individual, null), request.media, changed) + History(userId, changed).deleted(S.OBJE, request.media, linkTo(request.individual)))
}

/**
 * Unlinks a multimedia object from the individual; when nothing else uses it, the object goes, with
 * its own notes, citations and reference numbers. The file stays stored: another object may refer
 * to it, and adding it again needs no upload.
 */
internal fun mediaUnlinkStatements(owner: Owner, id: Int, changed: String): List<SqlStatement> {
    val onlyThisUse = "SELECT o.id FROM ${S.OBJE.name} o WHERE o.id = ? AND (${PersonQuery.objectUses("o.id")}) = 1"
    return listOf(
        SqlStatement("DELETE FROM ${S.OBJE.name} WHERE id IN ($onlyThisUse)", listOf(id)),
        SqlStatement("DELETE FROM ${S.LINK_INDI_OBJE.name} WHERE indi_id = ? AND obje_id = ?", listOf(owner.individual, id)),
    ) + unusedStatements() + ownerChange(owner, changed)
}

/**
 * The arrow to [MediaArrowRequest.person] on the image: replaced, or removed. An arrow is not part
 * of the GEDCOM data, so no change date.
 */
internal suspend fun setArrow(db: D1Database, request: MediaArrowRequest, history: History? = null) {
    if (!request.isValid) badRequest("An arrow needs a point within the image")
    requireMediaOf(db, request.individual, request.media)
    requireMediaOf(db, request.person, request.media)
    val (x, y) = request.x to request.y
    val delete = SqlStatement("DELETE FROM ${S.ARROWS.name} WHERE indi_id = ? AND obje_id = ?", listOf(request.person, request.media))
    val insert = if (x == null || y == null) null else SqlStatement(
        "INSERT INTO ${S.ARROWS.name} (indi_id, obje_id, pos_x, pos_y) VALUES (?, ?, ?, ?)",
        listOf(request.person, request.media, x, y),
    )
    val existed = history != null &&
        ids(db, "SELECT obje_id AS id FROM ${S.ARROWS.name} WHERE indi_id = ? AND obje_id = ?", request.person, request.media).isNotEmpty()
    val arrow = "arrow to individual ${request.person}"
    val historyRow = when {
        history == null -> null
        insert == null -> if (existed) history.deleted(S.OBJE, request.media, arrow) else null
        existed -> history.updated(S.OBJE, request.media, arrow)
        else -> history.inserted(S.OBJE, request.media, arrow)
    }
    run(db, listOfNotNull(delete, insert, historyRow))
}

/**
 * Links the image to another individual (who is on it too), or no longer: then their arrow goes
 * (a trigger), and the object when nobody uses it anymore.
 */
internal suspend fun linkMediaPerson(db: D1Database, request: MediaPersonRequest, changed: String, userId: Int? = null) {
    requireMediaOf(db, request.individual, request.media)
    val owner = Owner(request.person, null)
    val history = History(userId, changed)
    if (request.remove) {
        requireMediaOf(db, request.person, request.media)
        run(db, mediaUnlinkStatements(owner, request.media, changed) + history.deleted(S.OBJE, request.media, linkTo(request.person)))
        return
    }
    partnerFamilies(db, request.person) // a 404 for an unknown individual
    val linked = ids(db, "SELECT obje_id AS id FROM ${S.LINK_INDI_OBJE.name} WHERE indi_id = ? AND obje_id = ?", request.person, request.media)
    if (linked.isNotEmpty()) return
    run(
        db,
        listOf(
            SqlStatement("INSERT INTO ${S.LINK_INDI_OBJE.name} (indi_id, obje_id) VALUES (?, ?)", listOf(request.person, request.media)),
            ownerChange(owner, changed),
            history.inserted(S.OBJE, request.media, linkTo(request.person)),
        ),
    )
}

/**
 * The individual's portrait: this image with its crop, and no other of theirs; or, without
 * [MediaPortraitRequest.portrait], no longer this one. It is GEDCOM data (_PRIM, _CROP), so the
 * individual gets a change date.
 */
internal suspend fun setPortrait(db: D1Database, request: MediaPortraitRequest, changed: String, userId: Int? = null) {
    if (!request.isValid) badRequest("A crop must lie within the image")
    requireMediaOf(db, request.individual, request.media)
    val link = S.LINK_INDI_OBJE.name
    val none = "is_portrait = NULL, crop_x = NULL, crop_y = NULL, crop_w = NULL, crop_h = NULL"
    val crop = request.crop
    val statements = if (request.portrait) listOf(
        SqlStatement("UPDATE $link SET $none WHERE indi_id = ? AND obje_id <> ?", listOf(request.individual, request.media)),
        SqlStatement(
            "UPDATE $link SET is_portrait = 1, crop_x = ?, crop_y = ?, crop_w = ?, crop_h = ? WHERE indi_id = ? AND obje_id = ?",
            listOf(crop?.x, crop?.y, crop?.w, crop?.h, request.individual, request.media),
        ),
    ) else listOf(
        SqlStatement("UPDATE $link SET $none WHERE indi_id = ? AND obje_id = ?", listOf(request.individual, request.media)),
    )
    run(db, statements + ownerChange(Owner(request.individual, null), changed) + History(userId, changed).updated(S.INDI, request.individual, "portrait"))
}
