package org.barend.aitona.account

const val EMAIL_MAX_LENGTH = 254
const val PASSWORD_MIN_LENGTH = 10
const val PASSWORD_MAX_LENGTH = 128
const val USER_NAME_MAX_LENGTH = 100

private val emailRegex = Regex("^[^@\\s]+@[^@\\s]+\\.[^@\\s]+$")

/** A rough check only: the email with the link proves the address. */
fun isEmailValid(email: String): Boolean =
    email.length <= EMAIL_MAX_LENGTH && emailRegex.matches(email)

fun isUserNameValid(name: String): Boolean =
    name.isNotBlank() && name.length <= USER_NAME_MAX_LENGTH

/** Email addresses are stored and compared in lower case. */
fun normalizedEmail(email: String): String = email.trim().lowercase()

/**
 * Why a new password is refused (docs/ACCOUNTS-PLAN.md, "Passwords"). Its name is the message of
 * the PASSWORD_RULES error, so the apps and the password pages show it in their own language.
 */
enum class PasswordProblem { TOO_SHORT, TOO_LONG, TOO_COMMON, PERSONAL }

/**
 * The most common passwords of at least PASSWORD_MIN_LENGTH characters, Dutch and English, in
 * lower case without spaces. Not complete, and not meant to be: it stops the obvious ones.
 */
private val commonPasswords = setOf(
    "0123456789", "1234567890", "12345678901", "123456789012", "0987654321", "9876543210",
    "1q2w3e4r5t", "qwertyuiop", "qwerty1234", "qwerty12345", "asdfghjkl1", "azertyuiop",
    "password12", "password123", "password1234", "passw0rd12", "wachtwoord", "wachtwoord1",
    "wachtwoord12", "wachtwoord123", "welkom1234", "welkom12345", "welkomwelkom", "iloveyou12",
    "abcdefghij", "abcdefghijk", "abc1234567", "stamboom12", "stamboom123", "genealogie",
    "genealogy1", "familie123", "voorouders",
)

/** Lower case, without spaces, and without what people add at the end ("Welkom2026!"). */
private fun core(text: String): String =
    text.lowercase().filterNot { it.isWhitespace() }.trimEnd { it.isDigit() || !it.isLetterOrDigit() }

/**
 * The first rule [password] breaks, or null. [personal]: what the password must not be, such as
 * the user's email address and name and the site's name. Any character is allowed.
 */
fun passwordProblem(password: String, personal: List<String> = emptyList()): PasswordProblem? {
    if (password.length < PASSWORD_MIN_LENGTH) return PasswordProblem.TOO_SHORT
    if (password.length > PASSWORD_MAX_LENGTH) return PasswordProblem.TOO_LONG
    val compact = password.lowercase().filterNot { it.isWhitespace() }
    if (compact in commonPasswords || compact.toSet().size <= 2) return PasswordProblem.TOO_COMMON
    // An address counts whole and by the part before the @; short parts (an initial) don't count
    val forbidden = personal.flatMap { listOf(it, it.substringBefore('@')) }.map { core(it) }.filter { it.length >= 4 }
    return if (core(password) in forbidden) PasswordProblem.PERSONAL else null
}
