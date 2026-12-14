package org.barend.aitona.account

// The common passwords that a new password must not be: service/passwords/common-passwords.txt,
// one per line ('#' starts a comment). index.js imports the file as text (a wrangler Text module)
// and puts it in globalThis.AITONA_COMMON_PASSWORDS; once per isolate it becomes a set.

private var commonPasswordSet: Set<String>? = null

/** The common passwords; empty, with an error in the log, when index.js didn't give them */
fun commonPasswords(): Set<String> = commonPasswordSet ?: run {
    val text: dynamic = js("globalThis.AITONA_COMMON_PASSWORDS")
    if (jsTypeOf(text) != "string") {
        console.error("No list of common passwords (globalThis.AITONA_COMMON_PASSWORDS): none is refused")
        return emptySet()
    }
    parseCommonPasswords(text.unsafeCast<String>()).also { commonPasswordSet = it }
}

/** The passwords of the list's [text]: one per line, in lower case, without the '#' comments */
fun parseCommonPasswords(text: String): Set<String> =
    text.lineSequence().map { it.trim().lowercase() }.filter { it.isNotEmpty() && !it.startsWith("#") }.toHashSet()
