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

/** Lower case, without spaces, and without what people add at the end ("Welkom2026!"). */
private fun core(text: String): String =
    text.lowercase().filterNot { it.isWhitespace() }.trimEnd { it.isDigit() || !it.isLetterOrDigit() }

/** The letters that digits and symbols stand for: "p@ssw0rd" is "password" */
private fun unleet(text: String): String = text.map { LEET[it] ?: it }.joinToString("")

private val LEET = mapOf('@' to 'a', '4' to 'a', '3' to 'e', '1' to 'i', '!' to 'i', '0' to 'o', '$' to 's', '5' to 's', '7' to 't')

/**
 * The first rule [password] breaks, or null. [personal]: what the password must not be, such as
 * the user's email address and name and the site's name. [common]: passwords that are too common,
 * in lower case without spaces (the service's service/passwords/common-passwords.txt; the apps
 * leave that check to the service). Any character is allowed.
 */
fun passwordProblem(password: String, personal: List<String> = emptyList(), common: Set<String> = emptySet()): PasswordProblem? {
    if (password.length < PASSWORD_MIN_LENGTH) return PasswordProblem.TOO_SHORT
    if (password.length > PASSWORD_MAX_LENGTH) return PasswordProblem.TOO_LONG
    val compact = password.lowercase().filterNot { it.isWhitespace() }
    if (compact.toSet().size <= 2) return PasswordProblem.TOO_COMMON
    // As it is, without the symbols at the end ("1234567890!"), without digits too ("Password123!"),
    // also at the start ("2026welkom"), and with the letters that digits and symbols stand for ("P@ssw0rd1")
    val letters = compact.trim { !it.isLetter() }
    val variants = listOf(
        compact, compact.trimEnd { !it.isLetterOrDigit() }, core(compact), letters, unleet(letters),
        unleet(compact.trimEnd { !it.isLetter() }).trimStart { !it.isLetter() },
    )
    if (variants.any { it in common }) return PasswordProblem.TOO_COMMON
    // An address counts whole and by the part before the @; short parts (an initial) don't count
    val forbidden = personal.flatMap { listOf(it, it.substringBefore('@')) }.map { core(it) }.filter { it.length >= 4 }
    return if (core(password) in forbidden) PasswordProblem.PERSONAL else null
}
