package org.barend.aitona

import kotlinx.coroutines.DelicateCoroutinesApi
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.GlobalScope
import kotlinx.coroutines.promise
import org.barend.aitona.cloudflare.ExecutionContext
import org.barend.aitona.foundation.Call
import org.barend.aitona.foundation.ERROR_CODE_GENERAL
import org.barend.aitona.foundation.Env
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.bearerToken
import org.barend.aitona.foundation.corsOrigin
import org.barend.aitona.foundation.createError
import org.barend.aitona.foundation.headersOf
import org.barend.aitona.foundation.textResponse
import org.barend.aitona.account.handleChangePassword
import org.barend.aitona.account.PATH_FIRST_ADMIN
import org.barend.aitona.account.PATH_FIRST_ADMIN_INVITE
import org.barend.aitona.account.PATH_UPLOAD_TOKEN
import org.barend.aitona.account.handleDeleteUser
import org.barend.aitona.account.handleFirstAdmin
import org.barend.aitona.account.handleFirstAdminInvite
import org.barend.aitona.account.handleUploadToken
import org.barend.aitona.account.handleInvite
import org.barend.aitona.account.PAGE_INVITE
import org.barend.aitona.account.PAGE_PASSWORD
import org.barend.aitona.account.PATH_ACCEPT
import org.barend.aitona.account.PATH_INFO
import org.barend.aitona.account.PATH_SET
import org.barend.aitona.account.TokenPurpose
import org.barend.aitona.account.handleLinkInfo
import org.barend.aitona.account.handleLinkPassword
import org.barend.aitona.account.handleLogin
import org.barend.aitona.account.handleLogout
import org.barend.aitona.account.handleMe
import org.barend.aitona.account.handlePasswordPage
import org.barend.aitona.account.handlePasswordReset
import org.barend.aitona.account.handleRefreshToken
import org.barend.aitona.account.handleResend
import org.barend.aitona.account.handleUpdateUser
import org.barend.aitona.account.handleUsers
import org.barend.aitona.gedcom.PATH_EXPORT
import org.barend.aitona.gedcom.PATH_IMPORT
import org.barend.aitona.gedcom.handleExport
import org.barend.aitona.gedcom.handleImport
import org.barend.aitona.gedcom.handleImportInfo
import org.barend.aitona.media.handleGetMedia
import org.barend.aitona.media.handleMediaLink
import org.barend.aitona.person.PATH_MEDIA_LINK
import org.barend.aitona.documents.PATH_DOCUMENTS
import org.barend.aitona.documents.PATH_DOCUMENTS_LINK
import org.barend.aitona.documents.handleDocumentLink
import org.barend.aitona.documents.handleDocuments
import org.barend.aitona.documents.handleGetDocument
import org.barend.aitona.config.PATH_CONFIG
import org.barend.aitona.config.handleConfig
import org.barend.aitona.info.PATH_TREE_INFO
import org.barend.aitona.info.handleTreeInfo
import org.barend.aitona.media.handleMissingMedia
import org.barend.aitona.media.handleUploadMedia
import org.barend.aitona.person.PATH_PERSON_EVENT
import org.barend.aitona.person.PATH_PERSON_EVENT_DELETE
import org.barend.aitona.person.PATH_PERSON_MEDIA
import org.barend.aitona.person.PATH_PERSON_MEDIA_ARROW
import org.barend.aitona.person.PATH_PERSON_MEDIA_PORTRAIT
import org.barend.aitona.person.PATH_PERSON_MEDIA_CHANGE
import org.barend.aitona.person.PATH_PERSON_MEDIA_DELETE
import org.barend.aitona.person.PATH_PERSON_MEDIA_PERSON
import org.barend.aitona.person.PATH_PERSON_NOTE
import org.barend.aitona.person.handleAddMedia
import org.barend.aitona.person.PATH_PERSON_RELATIVE
import org.barend.aitona.person.handleAddRelative
import org.barend.aitona.person.PATH_PERSON_RELATIVE_LINK
import org.barend.aitona.person.PATH_PERSON_RELATIVE_UNLINK
import org.barend.aitona.person.PATH_PERSON_CHILDREN_SORT
import org.barend.aitona.person.handleLinkRelative
import org.barend.aitona.person.handleUnlink
import org.barend.aitona.person.handleSortChildren
import org.barend.aitona.person.PATH_PERSON_DELETE
import org.barend.aitona.person.handleDeleteIndividual
import org.barend.aitona.person.handleChangeMedia
import org.barend.aitona.person.handleDeleteMedia
import org.barend.aitona.person.handleMediaArrow
import org.barend.aitona.person.handleMediaPortrait
import org.barend.aitona.person.handleMediaPerson
import org.barend.aitona.person.PATH_PERSON_NOTE_DELETE
import org.barend.aitona.person.PATH_SOURCES
import org.barend.aitona.person.PATH_EVENT_TYPES
import org.barend.aitona.person.handleEventTypes
import org.barend.aitona.person.PATH_PERSON_CITATION
import org.barend.aitona.person.PATH_PERSON_CITATION_DELETE
import org.barend.aitona.person.PATH_PERSON_CITATION_MOVE
import org.barend.aitona.person.handleSources
import org.barend.aitona.person.PATH_SOURCE
import org.barend.aitona.person.PATH_SOURCE_SAVE
import org.barend.aitona.person.PATH_SOURCE_DELETE
import org.barend.aitona.person.PATH_REPOSITORIES
import org.barend.aitona.person.PATH_REPOSITORY_SAVE
import org.barend.aitona.person.PATH_REPOSITORY_DELETE
import org.barend.aitona.person.handleSource
import org.barend.aitona.person.handleSaveSource
import org.barend.aitona.person.handleDeleteSource
import org.barend.aitona.person.handleRepositories
import org.barend.aitona.person.handleSaveRepository
import org.barend.aitona.person.handleDeleteRepository
import org.barend.aitona.person.handleSaveCitation
import org.barend.aitona.person.handleDeleteCitation
import org.barend.aitona.person.handleMoveCitation
import org.barend.aitona.person.PATH_PERSON_NOTE_MOVE
import org.barend.aitona.person.handleMoveNote
import org.barend.aitona.person.handleDeleteNote
import org.barend.aitona.person.handleSaveNote
import org.barend.aitona.person.PATH_PERSON_NAMES
import org.barend.aitona.person.handleDeleteEvent
import org.barend.aitona.person.handleSaveEvent
import org.barend.aitona.person.handleNames
import org.barend.aitona.person.handlePerson
import org.barend.aitona.tree.handleTree
import web.http.Request
import web.http.Response
import web.http.ResponseInit
import web.url.URL
import kotlin.js.Promise

/**
 * The one function the runtime calls: index.js reaches it as org.barend.aitona.handleRequest,
 * the package path, so it lives in the root package and not in foundation.
 */
@OptIn(ExperimentalJsExport::class, DelicateCoroutinesApi::class)
@JsExport
fun handleRequest(request: Request, env: Env, ctx: ExecutionContext): Promise<Response> =
    // Unconfined, always: the runtime cancels continuations scheduled across requests
    GlobalScope.promise(Dispatchers.Unconfined) {
        val origin = request.headers.get("Origin")
        val url = URL(request.url)
        val corsOrigin = corsOrigin(origin, env.ALLOWED_ORIGIN, url.origin)
        if (origin != null && corsOrigin == null) console.warn("CORS: origin $origin is not in ALLOWED_ORIGIN")
        val method = request.method.toString()
        val response = if (method == "OPTIONS") {
            preflightResponse()
        } else {
            val path = url.pathname.trimEnd('/').ifEmpty { "/" }
            val call = Call(request, url, env, ctx, bearerToken(request.headers.get("Authorization")))
            try {
                route(method, path, call)
            } catch (e: ServiceException) {
                createError(e.code, e.message ?: "", e.status, e.detail)
            } catch (e: Throwable) {
                console.error("Unexpected failure on $path: ${e.message}")
                createError(ERROR_CODE_GENERAL, "Internal error", 500)
            }
        }
        // CORS, once, here. Vary always: the answer differs by Origin, also when it is refused
        if (corsOrigin != null) response.headers.set("Access-Control-Allow-Origin", corsOrigin)
        response.headers.append("Vary", "Origin")
        response
    }

private suspend fun route(method: String, path: String, call: Call): Response = when (method) {
    "GET" -> when {
        path == "/" -> textResponse("Aitona service", "text/plain; charset=utf-8")
        path == "/users" -> handleUsers(call)
        path == "/$PATH_FIRST_ADMIN" -> handleFirstAdmin(call)
        path == "/$PATH_EXPORT" -> handleExport(call)
        path == "/$PATH_IMPORT" -> handleImportInfo(call)
        path == "/$PAGE_INVITE" -> handlePasswordPage(call, isInvite = true)
        path == "/$PAGE_PASSWORD" -> handlePasswordPage(call, isInvite = false)
        // /documents/<file>
        path.startsWith("/$PATH_DOCUMENTS/") -> handleGetDocument(call, path.removePrefix("/$PATH_DOCUMENTS/"))
        // /media/<sha256>/<variant>
        path.startsWith("/media/") -> {
            val parts = path.removePrefix("/media/").split('/')
            if (parts.size != 2) notFound()
            handleGetMedia(call, parts[0], parts[1])
        }
        else -> notFound()
    }
    "POST" -> when (path) {
        "/$PATH_IMPORT" -> handleImport(call)
        "/tree" -> handleTree(call)
        "/$PATH_TREE_INFO" -> handleTreeInfo(call)
        "/$PATH_CONFIG" -> handleConfig(call)
        "/person" -> handlePerson(call)
        "/$PATH_PERSON_NAMES" -> handleNames(call)
        "/$PATH_PERSON_EVENT" -> handleSaveEvent(call)
        "/$PATH_PERSON_EVENT_DELETE" -> handleDeleteEvent(call)
        "/$PATH_EVENT_TYPES" -> handleEventTypes(call)
        "/$PATH_PERSON_NOTE" -> handleSaveNote(call)
        "/$PATH_PERSON_NOTE_DELETE" -> handleDeleteNote(call)
        "/$PATH_PERSON_NOTE_MOVE" -> handleMoveNote(call)
        "/$PATH_SOURCES" -> handleSources(call)
        "/$PATH_SOURCE" -> handleSource(call)
        "/$PATH_SOURCE_SAVE" -> handleSaveSource(call)
        "/$PATH_SOURCE_DELETE" -> handleDeleteSource(call)
        "/$PATH_REPOSITORIES" -> handleRepositories(call)
        "/$PATH_REPOSITORY_SAVE" -> handleSaveRepository(call)
        "/$PATH_REPOSITORY_DELETE" -> handleDeleteRepository(call)
        "/$PATH_PERSON_CITATION" -> handleSaveCitation(call)
        "/$PATH_PERSON_CITATION_DELETE" -> handleDeleteCitation(call)
        "/$PATH_PERSON_CITATION_MOVE" -> handleMoveCitation(call)
        "/$PATH_PERSON_MEDIA" -> handleAddMedia(call)
        "/$PATH_PERSON_RELATIVE" -> handleAddRelative(call)
        "/$PATH_PERSON_RELATIVE_LINK" -> handleLinkRelative(call)
        "/$PATH_PERSON_RELATIVE_UNLINK" -> handleUnlink(call)
        "/$PATH_PERSON_CHILDREN_SORT" -> handleSortChildren(call)
        "/$PATH_PERSON_DELETE" -> handleDeleteIndividual(call)
        "/$PATH_PERSON_MEDIA_CHANGE" -> handleChangeMedia(call)
        "/$PATH_PERSON_MEDIA_DELETE" -> handleDeleteMedia(call)
        "/$PATH_PERSON_MEDIA_ARROW" -> handleMediaArrow(call)
        "/$PATH_PERSON_MEDIA_PORTRAIT" -> handleMediaPortrait(call)
        "/$PATH_PERSON_MEDIA_PERSON" -> handleMediaPerson(call)
        "/media" -> handleUploadMedia(call)
        "/media/missing" -> handleMissingMedia(call)
        "/$PATH_MEDIA_LINK" -> handleMediaLink(call)
        "/$PATH_DOCUMENTS" -> handleDocuments(call)
        "/$PATH_DOCUMENTS_LINK" -> handleDocumentLink(call)
        "/login" -> handleLogin(call)
        "/refresh_token" -> handleRefreshToken(call)
        "/logout" -> handleLogout(call)
        "/password_reset" -> handlePasswordReset(call)
        "/change_password" -> handleChangePassword(call)
        "/$PAGE_INVITE/$PATH_INFO" -> handleLinkInfo(call, TokenPurpose.INVITE)
        "/$PAGE_INVITE/$PATH_ACCEPT" -> handleLinkPassword(call, TokenPurpose.INVITE)
        "/$PAGE_PASSWORD/$PATH_INFO" -> handleLinkInfo(call, TokenPurpose.RESET)
        "/$PAGE_PASSWORD/$PATH_SET" -> handleLinkPassword(call, TokenPurpose.RESET)
        "/me" -> handleMe(call)
        "/users/invite" -> handleInvite(call)
        "/users/update" -> handleUpdateUser(call)
        "/users/resend" -> handleResend(call)
        "/users/delete" -> handleDeleteUser(call)
        "/$PATH_FIRST_ADMIN_INVITE" -> handleFirstAdminInvite(call)
        "/$PATH_UPLOAD_TOKEN" -> handleUploadToken(call)
        else -> notFound()
    }
    else -> throw ServiceException(ERROR_CODE_GENERAL, "Method not allowed", 405)
}

private fun notFound(): Nothing = throw ServiceException(ERROR_CODE_GENERAL, "Not found", 404)

private fun preflightResponse(): Response =
    Response(null, ResponseInit(status = 204.toShort(), headers = headersOf(
        "Access-Control-Allow-Methods" to "GET, POST, OPTIONS",
        "Access-Control-Allow-Headers" to "Authorization, Content-Type",
        "Access-Control-Max-Age" to "86400",
    )))
