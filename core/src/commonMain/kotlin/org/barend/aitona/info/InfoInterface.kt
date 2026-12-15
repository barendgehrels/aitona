package org.barend.aitona.info

import kotlinx.serialization.Serializable

// The information of the family (the Info page): a Markdown file in R2 per language, uploaded
// by the administrator with wrangler, as the texts of the emails are:
//   texts/tree-info.md      English (and the fallback of every language)
//   texts/tree-info-nl.md   Dutch, and so on
// Only "#" (title), "##" (subtitle) and plain paragraphs: no lists, bold or italic, no HTML.
//   POST /tree-info   the file in the app's language, as markdown ("" when there is none)

const val PATH_TREE_INFO = "tree-info"

/** The R2 key of the English file; other languages are next to it: tree-info-nl.md */
const val TREE_INFO_KEY = "texts/tree-info.md"

/** The largest file the service serves: a family's page, not a book */
const val MAX_TREE_INFO_LENGTH = 100_000

/**
 * The R2 key of the file in [language] ("nl"): the English file for "", "en", and for anything
 * that is not two lowercase letters.
 */
fun treeInfoKey(language: String): String {
    val code = language.trim().lowercase()
    return if (code.length == 2 && code.all { it in 'a'..'z' } && code != "en") {
        "texts/tree-info-$code.md"
    } else {
        TREE_INFO_KEY
    }
}

/** The body of POST /tree-info: the app's language ("nl"); empty, or no body, for English */
@Serializable
data class TreeInfoRequest(val language: String = "")

/** The answer of POST /tree-info: the Markdown text, empty when the family has none yet */
@Serializable
data class TreeInfoResponse(val markdown: String = "")
