package org.barend.aitona.authentication

import kotlinx.coroutines.await
import org.khronos.webgl.ArrayBuffer
import org.khronos.webgl.Int8Array
import kotlin.io.encoding.Base64
import kotlin.io.encoding.ExperimentalEncodingApi
import kotlin.js.Promise

// WebCrypto, only the calls the service needs: HMAC (access tokens, media links), SHA-256 (stored
// tokens) and PBKDF2 (passwords). The same API in Workers and in Node, where the tests run.

external interface CryptoKey

private external interface SubtleCrypto {
    fun importKey(
        format: String, keyData: dynamic, algorithm: dynamic, extractable: Boolean, keyUsages: Array<String>,
    ): Promise<CryptoKey>

    fun sign(algorithm: String, key: CryptoKey, data: ByteArray): Promise<ArrayBuffer>

    fun digest(algorithm: String, data: ByteArray): Promise<ArrayBuffer>

    fun deriveBits(algorithm: dynamic, key: CryptoKey, length: Int): Promise<ArrayBuffer>
}

private external interface Crypto {
    val subtle: SubtleCrypto

    fun getRandomValues(array: ByteArray): ByteArray
}

private external val crypto: Crypto

private const val HMAC = "HMAC"
private const val SHA_256 = "SHA-256"

private fun ArrayBuffer.toByteArray(): ByteArray = Int8Array(this).unsafeCast<ByteArray>()

/** HMAC-SHA256 of [message] with [key]. */
suspend fun hmacSha256(key: ByteArray, message: ByteArray): ByteArray {
    val algorithm: dynamic = js("({})")
    algorithm.name = HMAC
    algorithm.hash = SHA_256
    val imported = crypto.subtle.importKey("raw", key, algorithm, false, arrayOf("sign")).await()
    return crypto.subtle.sign(HMAC, imported, message).await().toByteArray()
}

suspend fun sha256(data: ByteArray): ByteArray = crypto.subtle.digest(SHA_256, data).await().toByteArray()

/** PBKDF2 with HMAC-SHA256: [byteCount] bytes. Workers allow at most 100,000 [iterations]. */
suspend fun pbkdf2Sha256(password: String, salt: ByteArray, iterations: Int, byteCount: Int): ByteArray {
    val key = crypto.subtle.importKey("raw", password.encodeToByteArray(), "PBKDF2", false, arrayOf("deriveBits")).await()
    val algorithm: dynamic = js("({})")
    algorithm.name = "PBKDF2"
    algorithm.hash = SHA_256
    algorithm.salt = salt
    algorithm.iterations = iterations
    return crypto.subtle.deriveBits(algorithm, key, byteCount * 8).await().toByteArray()
}

/** Cryptographically random bytes. */
fun randomBytes(count: Int): ByteArray = crypto.getRandomValues(ByteArray(count))

/** Whether [a] and [b] are equal, in a time that depends only on their length. */
fun constantTimeEquals(a: ByteArray, b: ByteArray): Boolean {
    if (a.size != b.size) return false
    var difference = 0
    for (i in a.indices) difference = difference or (a[i].toInt() xor b[i].toInt())
    return difference == 0
}

/** Base64url without padding: tokens, JWT parts, and hashes stored in the database. */
@OptIn(ExperimentalEncodingApi::class)
val base64Url = Base64.UrlSafe.withPadding(Base64.PaddingOption.ABSENT_OPTIONAL)

/** A random token of 32 bytes, for a refresh token or an email's link. */
fun randomToken(): String = base64Url.encode(randomBytes(32))

/**
 * How a random token is stored: its SHA-256. A plain hash is enough, because the token has 256
 * random bits and can't be guessed; whoever reads the database can't use what is stored.
 */
suspend fun tokenHash(token: String): String = base64Url.encode(sha256(token.encodeToByteArray()))
