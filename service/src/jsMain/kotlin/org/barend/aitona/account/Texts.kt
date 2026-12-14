package org.barend.aitona.account

import kotlinx.coroutines.await
import org.barend.aitona.foundation.ERROR_CODE_GENERAL
import org.barend.aitona.foundation.Env
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.nowSeconds
import org.barend.aitona.foundation.requireMedia
import org.barend.aitona.foundation.serviceJson

// The texts of the emails and of the password pages are not in the code: they are in R2, one JSON
// object per language (texts/en.json, texts/nl.json, …), keys to texts with placeholders such as
// {site} and {name}. The repository has standard ones in service/texts (README.md, "Texts").
// A language's own file goes over English, key by key; without texts/en.json nothing is sent.

const val TEXTS_PREFIX = "texts/"
const val DEFAULT_LANGUAGE = "en"

/** How long a worker keeps the texts it read: a new file in R2 works within this, without a deploy */
private const val TEXTS_CACHE_SECONDS = 300

/** Two lowercase letters ("nl" of "nl-BE"); null when [language] is not a language */
fun languageCode(language: String?): String? =
    language?.trim()?.lowercase()?.take(2)?.takeIf { it.length == 2 && it.all { c -> c in 'a'..'z' } }

/** The first language of an Accept-Language header: "nl" of "nl-NL,nl;q=0.9,en;q=0.8" */
fun firstAcceptedLanguage(header: String?): String? =
    header?.split(',')?.firstNotNullOfOrNull { languageCode(it.substringBefore(';')) }

/** The texts of one language: those of the language's file over the English ones */
class Texts(val language: String, private val values: Map<String, String>) {
    /** The text of [key], with the placeholders of [values] filled in; a missing key shows itself */
    fun get(key: String, vararg values: Pair<String, Any?>): String =
        fill(this.values[key] ?: key, *values)

    /** All texts whose key starts with [prefix], filled with [values] (for the password page's script) */
    fun all(prefix: String, vararg values: Pair<String, Any?>): Map<String, String> =
        this.values.filterKeys { it.startsWith(prefix) }.mapValues { fill(it.value, *values) }
}

/** Fills {name} placeholders; the others stay, for the page's script */
fun fill(text: String, vararg values: Pair<String, Any?>): String =
    values.fold(text) { result, (name, value) -> result.replace("{$name}", value?.toString().orEmpty()) }

private class Cached(val at: Long, val values: Map<String, String>?)

private val cache = mutableMapOf<String, Cached>()

/** texts/<language>.json of R2; null when it isn't there, or isn't a JSON object of texts (logged) */
private suspend fun read(env: Env, language: String): Map<String, String>? {
    val now = nowSeconds()
    cache[language]?.takeIf { now - it.at < TEXTS_CACHE_SECONDS }?.let { return it.values }
    val key = "$TEXTS_PREFIX$language.json"
    val stored = requireMedia(env).get(key).await()
    val values = stored?.let { body ->
        runCatching { serviceJson.decodeFromString<Map<String, String>>(body.text().await()) }
            .onFailure { console.error("$key is not a JSON object of texts: ${it.message}") }
            .getOrNull()
    }
    cache[language] = Cached(now, values)
    return values
}

/**
 * The texts in [language] (else English): a 500 when texts/en.json is not in R2, which the log
 * names, so that no email goes out half empty.
 */
suspend fun loadTexts(env: Env, language: String?): Texts {
    val english = read(env, DEFAULT_LANGUAGE) ?: run {
        console.error(
            "No ${TEXTS_PREFIX}$DEFAULT_LANGUAGE.json at the top of the R2 bucket of MEDIA (not under documents/). From service/: " +
                "npx wrangler r2 object put <bucket>/${TEXTS_PREFIX}$DEFAULT_LANGUAGE.json --file texts/$DEFAULT_LANGUAGE.json " +
                "--local (or --remote --env <tree>), and the same for the other languages (README.md, \"Texts\")",
        )
        throw ServiceException(ERROR_CODE_GENERAL, "The texts of the emails are missing on the server", 500)
    }
    val code = languageCode(language) ?: DEFAULT_LANGUAGE
    val own = if (code == DEFAULT_LANGUAGE) null else read(env, code)
    return Texts(if (own != null) code else DEFAULT_LANGUAGE, english + own.orEmpty())
}

/** For the tests: forget what was read */
internal fun clearTextsCache() = cache.clear()
