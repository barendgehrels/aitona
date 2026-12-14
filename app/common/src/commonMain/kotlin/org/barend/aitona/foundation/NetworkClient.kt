package org.barend.aitona.foundation

import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.bearerAuth
import io.ktor.client.request.get
import io.ktor.client.request.post
import io.ktor.client.request.setBody
import io.ktor.client.statement.HttpResponse
import io.ktor.client.statement.bodyAsText
import io.ktor.client.statement.readRawBytes
import io.ktor.http.ContentType
import org.barend.aitona.gedcom.fileNameOfDisposition
import io.ktor.http.contentType
import io.ktor.http.isSuccess
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CancellationException
import kotlinx.serialization.json.Json

/** A failure answered by the service: [code] is one of core's error codes, [detail] as in ErrorBody. */
class ApiException(val code: Int, message: String, val status: Int, val detail: String? = null) : Exception(message)

/** The one way to the service. */
object NetworkClient {
    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false
    }

    val client = HttpClient {
        install(ContentNegotiation) { json(json) }
        expectSuccess = false
    }

    /**
     * POST [request] as JSON to [path] and decode the answer as [Res]. Both types are reified:
     * JS and Wasm have no reflection. [Req] is Unit for a call without body.
     */
    suspend inline fun <reified Req, reified Res> postJson(
        path: String,
        request: Req? = null,
        idToken: String? = null,
    ): Result<Res> = try {
        val response = client.post("${Configuration.csUrl}/$path") {
            if (idToken != null) bearerAuth(idToken)
            if (request != null && request !is Unit) {
                contentType(ContentType.Application.Json)
                setBody(request)
            }
        }
        if (response.status.isSuccess()) Result.success(response.body<Res>())
        else Result.failure(apiException(response))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log("Call $path failed: ${e.message}")
        Result.failure(e)
    }

    /** POST [bytes] (of [contentType]) to [path] with the query [parameters], and decode the answer as [Res] */
    suspend inline fun <reified Res> postBytes(
        path: String,
        parameters: Map<String, String>,
        bytes: ByteArray,
        contentType: String,
        idToken: String? = null,
    ): Result<Res> = try {
        val response = client.post("${Configuration.csUrl}/$path") {
            url { parameters.forEach { (name, value) -> this.parameters.append(name, value) } }
            if (idToken != null) bearerAuth(idToken)
            contentType(ContentType.parse(contentType))
            setBody(bytes)
        }
        if (response.status.isSuccess()) Result.success(response.body<Res>())
        else Result.failure(apiException(response))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log("Call $path failed: ${e.message}")
        Result.failure(e)
    }

    /** GET [path] and decode the answer as [Res] */
    suspend inline fun <reified Res> getJson(path: String, idToken: String? = null): Result<Res> = try {
        val response = client.get("${Configuration.csUrl}/$path") {
            if (idToken != null) bearerAuth(idToken)
        }
        if (response.status.isSuccess()) Result.success(response.body<Res>())
        else Result.failure(apiException(response))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log("Get $path failed: ${e.message}")
        Result.failure(e)
    }

    /** GET [path] as bytes: an image or another file */
    suspend fun getBytes(path: String, idToken: String? = null): Result<ByteArray> = try {
        val response = client.get("${Configuration.csUrl}/$path") {
            if (idToken != null) bearerAuth(idToken)
        }
        if (response.status.isSuccess()) Result.success(response.readRawBytes())
        else Result.failure(apiException(response))
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log("Get $path failed: ${e.message}")
        Result.failure(e)
    }

    /** GET [path] as text, with the file name of its Content-Disposition (null without one) */
    suspend fun getTextFile(path: String, idToken: String? = null): Result<Pair<String?, String>> = try {
        val response = client.get("${Configuration.csUrl}/$path") {
            if (idToken != null) bearerAuth(idToken)
        }
        if (response.status.isSuccess()) {
            val name = fileNameOfDisposition(response.headers["Content-Disposition"])
            Result.success(name to response.readRawBytes().decodeToString())
        } else {
            Result.failure(apiException(response))
        }
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        log("Get $path failed: ${e.message}")
        Result.failure(e)
    }

    /** The full URL of [path], to open outside the app (in a browser) */
    fun url(path: String): String = "${Configuration.csUrl}/$path"

    suspend fun apiException(response: HttpResponse): ApiException =
        apiExceptionOf(response.status.value, response.status.description, response.bodyAsText())
}

/**
 * The failure of an answer with [status]: the service's ErrorBody, or for anything else (an HTML
 * error page of Cloudflare, say) the [description] of the status, not the whole page.
 */
fun apiExceptionOf(status: Int, description: String, text: String): ApiException {
    val body = runCatching { NetworkClient.json.decodeFromString<ErrorBody>(text) }.getOrNull()
    return ApiException(body?.code ?: ERROR_CODE_GENERAL, body?.errorMessage ?: description, status, body?.detail)
}
