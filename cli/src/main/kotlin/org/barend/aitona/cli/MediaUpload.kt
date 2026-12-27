package org.barend.aitona.cli

import kotlinx.serialization.json.Json
import org.barend.aitona.account.UPLOAD_TOKEN_VARIABLE
import org.barend.aitona.config.ServiceConfig
import org.barend.aitona.importer.ImportedDatabase
import org.barend.aitona.importer.Schema
import org.barend.aitona.person.MEDIA_FILE_PARAMETER
import org.barend.aitona.person.MAX_MEDIA_BYTES
import org.barend.aitona.person.MediaFile
import org.barend.aitona.person.MediaUploadResponse
import org.barend.aitona.person.MissingMediaRequest
import org.barend.aitona.person.MissingMediaResponse
import org.barend.aitona.person.contentTypeOf
import java.io.File
import java.net.URI
import java.net.URLEncoder
import java.net.http.HttpClient
import java.net.http.HttpRequest
import java.net.http.HttpResponse
import java.security.MessageDigest
import java.time.Duration
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicInteger

/** The environment variable with an upload token (the Studio's settings, "Upload media") */
const val TOKEN_VARIABLE = UPLOAD_TOKEN_VARIABLE

private const val PARALLEL_UPLOADS = 4

/** A media file as the GEDCOM names it, and where it is on this computer */
data class LocalMedia(val file: String, val form: String?, val local: File)

/**
 * Where the file of an OBJE is: as written (absolute), relative to the GEDCOM file, or in
 * [mediaDir], by its path or else by its name only (for old paths such as C:\Photos\opa.jpg).
 */
fun resolveMediaFile(path: String, baseDir: File, mediaDir: File?): File? {
    val unixPath = path.replace('\\', '/')
    val name = unixPath.substringAfterLast('/')
    val candidates = buildList {
        add(File(path))
        add(File(unixPath))
        add(File(baseDir, unixPath))
        if (mediaDir != null) {
            add(File(mediaDir, unixPath.trimStart('/').substringAfter(":/", unixPath.trimStart('/'))))
            add(File(mediaDir, name))
        }
    }
    return candidates.firstOrNull { it.isFile }
}

/** The distinct files of all OBJE records, with their FORM */
fun mediaFiles(db: ImportedDatabase): List<Pair<String, String?>> =
    db.rows(Schema.OBJE).mapNotNull { row ->
        (row["gcFILE"] as? String)?.takeIf { it.isNotBlank() }?.let { it to row["gcFORM"] as? String }
    }.distinctBy { it.first }

fun sha256Of(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(1 shl 16)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            digest.update(buffer, 0, n)
        }
    }
    return digest.digest().joinToString("") { "%02x".format(it) }
}

/**
 * Uploads the media files of a GEDCOM file to the service: only those it doesn't have yet, or
 * has with other contents. Prints what it does; returns false when something failed.
 */
fun uploadMedia(db: ImportedDatabase, gedcom: File, serviceUrl: String, token: String, mediaDir: File?): Boolean {
    val baseDir = gedcom.absoluteFile.parentFile
    val all = mediaFiles(db)
    val found = mutableListOf<LocalMedia>()
    val notFound = mutableListOf<String>()
    for ((file, form) in all) {
        val local = resolveMediaFile(file, baseDir, mediaDir)
        if (local == null) notFound += file else found += LocalMedia(file, form, local)
    }
    println("${all.size} media files in ${gedcom.name}: ${found.size} found here, ${notFound.size} not found")
    notFound.forEach { println("  not found: $it") }
    val client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(20)).build()
    val base = serviceUrl.trimEnd('/')
    val json = Json { ignoreUnknownKeys = true }
    val maxBytes = maxMediaBytesOf(client, json, base)
    val tooLarge = found.filter { it.local.length() > maxBytes }
    tooLarge.forEach { println("  too large (over ${maxBytes / 1024 / 1024} MB): ${it.file}") }

    val candidates = (found - tooLarge.toSet()).map { it to sha256Of(it.local) }

    val missingRequest = MissingMediaRequest(candidates.map { (media, sha) -> MediaFile(media.file, sha) })
    val missingResponse = client.send(
        HttpRequest.newBuilder(URI("$base/media/missing"))
            .header("Authorization", "Bearer $token")
            .header("Content-Type", "application/json")
            .POST(HttpRequest.BodyPublishers.ofString(json.encodeToString(missingRequest)))
            .build(),
        HttpResponse.BodyHandlers.ofString(),
    )
    if (missingResponse.statusCode() != 200) {
        System.err.println("The service refused: ${missingResponse.statusCode()} ${missingResponse.body()}")
        return false
    }
    val missing = json.decodeFromString<MissingMediaResponse>(missingResponse.body()).missing.toSet()
    val toUpload = candidates.filter { (media, _) -> media.file in missing }
    println("${candidates.size - toUpload.size} unchanged, ${toUpload.size} to upload")

    val done = AtomicInteger()
    val failed = AtomicInteger()
    val pool = Executors.newFixedThreadPool(PARALLEL_UPLOADS)
    for ((media, _) in toUpload) {
        pool.execute {
            val result = runCatching { upload(client, json, base, token, media) }
            val n = done.incrementAndGet()
            val size = "%.1f MB".format(media.local.length() / 1024.0 / 1024.0)
            result.fold(
                onSuccess = { r -> println("[$n/${toUpload.size}] ${media.file} ($size)${if (r.display) "" else ", no display copy"}") },
                onFailure = { e ->
                    failed.incrementAndGet()
                    println("[$n/${toUpload.size}] ${media.file} ($size) FAILED: ${e.message}")
                },
            )
        }
    }
    pool.shutdown()
    pool.awaitTermination(1, TimeUnit.DAYS)
    println("Uploaded ${toUpload.size - failed.get()}, failed ${failed.get()}, not found ${notFound.size}, too large ${tooLarge.size}")
    return failed.get() == 0
}

/** The largest media file of the service (POST /config); the default of core when it can't be read */
fun maxMediaBytesOf(client: HttpClient, json: Json, base: String): Long = runCatching {
    val response = client.send(
        HttpRequest.newBuilder(URI("$base/config")).POST(HttpRequest.BodyPublishers.noBody()).build(),
        HttpResponse.BodyHandlers.ofString(),
    )
    if (response.statusCode() == 200) json.decodeFromString<ServiceConfig>(response.body()).maxMediaBytes else null
}.getOrNull() ?: MAX_MEDIA_BYTES.also { println("The service's limit for media files is unknown; using ${it / 1024 / 1024} MB") }

private const val RATE_LIMIT_WAIT_MILLIS = 5_000L
private const val MAX_RATE_LIMIT_WAITS = 60

private fun upload(client: HttpClient, json: Json, base: String, token: String, media: LocalMedia): MediaUploadResponse {
    val query = "$MEDIA_FILE_PARAMETER=" + URLEncoder.encode(media.file, Charsets.UTF_8)
    val request = HttpRequest.newBuilder(URI("$base/media?$query"))
        .header("Authorization", "Bearer $token")
        .header("Content-Type", contentTypeOf(media.file, media.form))
        .timeout(Duration.ofMinutes(5))
        .POST(HttpRequest.BodyPublishers.ofFile(media.local.toPath()))
        .build()
    // Once more after a failure: a long run meets a hiccup now and then. Too many uploads at once
    // (429, the service's UPLOAD_LIMITER): wait, and try again, for a while
    var last: Exception? = null
    var failures = 0
    var waits = 0
    while (failures < 2) {
        try {
            val response = client.send(request, HttpResponse.BodyHandlers.ofString())
            if (response.statusCode() == 200) return json.decodeFromString<MediaUploadResponse>(response.body())
            last = IllegalStateException("${response.statusCode()} ${response.body()}")
            if (response.statusCode() == 429 && waits < MAX_RATE_LIMIT_WAITS) {
                waits++
                Thread.sleep(RATE_LIMIT_WAIT_MILLIS)
                continue
            }
            if (response.statusCode() in 400..499) throw last
        } catch (e: java.io.IOException) {
            last = e
        }
        failures++
    }
    throw last!!
}
