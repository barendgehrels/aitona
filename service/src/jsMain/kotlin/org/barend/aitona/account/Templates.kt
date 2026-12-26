package org.barend.aitona.account

import kotlinx.coroutines.await
import org.barend.aitona.foundation.ERROR_CODE_GENERAL
import org.barend.aitona.foundation.Env
import org.barend.aitona.foundation.ServiceException
import org.barend.aitona.foundation.nowSeconds
import org.barend.aitona.foundation.requireMedia

// The HTML of the emails and of the password pages is not in the code: it is in R2, one template per
// language (texts/invite-mail.en.html, texts/password-page.nl.html, …), with placeholders such as
// {site} and {name}. The repository has standard ones in service/texts (README.md, "Texts and
// templates"). A template is read again within a few minutes, so a change needs no deploy.

const val TEXTS_PREFIX = "texts/"
const val DEFAULT_LANGUAGE = "en"

/** How long a worker keeps the files it read: a new file in R2 works within this, without a deploy */
private const val TEMPLATE_CACHE_SECONDS = 300

/** Two lowercase letters ("nl" of "nl-BE"); null when [language] is not a language */
fun languageCode(language: String?): String? =
    language?.trim()?.lowercase()?.take(2)?.takeIf { it.length == 2 && it.all { c -> c in 'a'..'z' } }

/** The first language of an Accept-Language header: "nl" of "nl-NL,nl;q=0.9,en;q=0.8" */
fun firstAcceptedLanguage(header: String?): String? =
    header?.split(',')?.firstNotNullOfOrNull { languageCode(it.substringBefore(';')) }

/** A template in the [language] it is in */
class Template(val language: String, val html: String)

/**
 * Fills a template in one pass. Placeholders:
 * - {name} is the value, or nothing when the name is not in [values] (a null value counts as absent);
 * - {?name}…{/name} is kept when the name has a value (not blank), and {!name}…{/name} when it has none.
 * A value is never filled again, so a name that contains "{…}" stays as it is. A name that isn't
 * in [values] stays too. The values are not escaped here: the caller does that for HTML.
 */
fun fillTemplate(template: String, values: Map<String, String?>): String {
    val present = { name: String -> values[name]?.isNotBlank() == true }
    val withBlocks = Regex("\\{([?!])([A-Za-z_]+)\\}([\\s\\S]*?)\\{/\\2\\}").replace(template) { match ->
        val (kind, name, content) = match.destructured
        if (present(name) == (kind == "?")) content else ""
    }
    return Regex("\\{([A-Za-z_]+)\\}").replace(withBlocks) { match ->
        val name = match.groupValues[1]
        if (name in values) values[name].orEmpty() else match.value
    }
}

/** The text of an HTML fragment for the text part of an email: tags out, line breaks kept, entities decoded */
fun htmlToText(html: String): String {
    val withoutHead = html.replace(Regex("<head[\\s\\S]*?</head>", RegexOption.IGNORE_CASE), "")
    val lines = withoutHead
        .replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
        .replace(Regex("</(p|h1|h2|h3|div|li|tr)>", RegexOption.IGNORE_CASE), "\n\n")
        .replace(Regex("<[^>]*>"), "")
        .let { decodeEntities(it) }
        .lines()
        .map { it.trim() }
    return lines.joinToString("\n").replace(Regex("\n{3,}"), "\n\n").trim()
}

/** The entities that escapeHtml makes, and the common ones, back to their characters */
fun decodeEntities(text: String): String =
    text.replace("&lt;", "<").replace("&gt;", ">").replace("&quot;", "\"").replace("&#39;", "'")
        .replace("&apos;", "'").replace("&nbsp;", " ").replace("&amp;", "&")

/** The subject of a mail template: its <title>, with the placeholders of [values] (not escaped) */
fun templateTitle(template: Template, values: Map<String, String?>): String {
    val title = Regex("<title>([\\s\\S]*?)</title>", RegexOption.IGNORE_CASE).find(template.html)?.groupValues?.get(1).orEmpty()
    return fillTemplate(decodeEntities(title.trim()), values)
}

private class Cached(val at: Long, val text: String?)

/** The files of R2 read lately, by key; a file that isn't there is remembered as null */
private val cache = mutableMapOf<String, Cached>()

/** The file [key] of R2 (at the top of the bucket of MEDIA) as text; null when it isn't there */
private suspend fun readFile(env: Env, key: String): String? {
    val now = nowSeconds()
    cache[key]?.takeIf { now - it.at < TEMPLATE_CACHE_SECONDS }?.let { return it.text }
    val text = requireMedia(env).get(key).await()?.text()?.await()
    cache[key] = Cached(now, text)
    return text
}

/**
 * The template [name] (e.g. "invite-mail", "password-page") in [language] (else English), from
 * texts/<name>.<language>.html of R2. Without the English one the mail or page can't be made: a 500.
 */
suspend fun loadTemplate(env: Env, name: String, language: String?): Template {
    val code = languageCode(language) ?: DEFAULT_LANGUAGE
    readFile(env, "$TEXTS_PREFIX$name.$code.html")?.let { return Template(code, it) }
    val english = readFile(env, "$TEXTS_PREFIX$name.$DEFAULT_LANGUAGE.html") ?: run {
        console.error(
            "No ${TEXTS_PREFIX}$name.$DEFAULT_LANGUAGE.html at the top of the R2 bucket of MEDIA " +
                "(README.md, \"Texts and templates\")",
        )
        throw ServiceException(ERROR_CODE_GENERAL, "A template of the service is missing on the server", 500)
    }
    return Template(DEFAULT_LANGUAGE, english)
}

/** For the tests: forget what was read */
internal fun clearTemplateCache() = cache.clear()
