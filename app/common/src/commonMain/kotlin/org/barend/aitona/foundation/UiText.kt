package org.barend.aitona.foundation

import androidx.compose.runtime.Composable
import org.jetbrains.compose.resources.PluralStringResource
import org.jetbrains.compose.resources.StringResource
import org.jetbrains.compose.resources.getPluralString
import org.jetbrains.compose.resources.getString
import org.jetbrains.compose.resources.pluralStringResource
import org.jetbrains.compose.resources.stringResource

/**
 * A text for the user, decided outside of Compose (a view model, a draft) and shown in the
 * user's language: a string resource with its arguments, or a text as it is (from the service).
 * An argument can be a UiText itself.
 */
sealed interface UiText {
    data class Plain(val text: String) : UiText
    data class Resource(val resource: StringResource, val args: List<Any> = emptyList()) : UiText
    data class Plural(val resource: PluralStringResource, val count: Int, val args: List<Any> = listOf(count)) : UiText
    /** "1 name, 2 events" */
    data class Joined(val parts: List<UiText>, val separator: String = ", ") : UiText
}

fun uiText(resource: StringResource, vararg args: Any): UiText = UiText.Resource(resource, args.toList())

/** The text in the user's language, in Compose */
@Composable
fun UiText.text(): String = when (this) {
    is UiText.Plain -> text
    is UiText.Resource -> stringResource(resource, *texts(args))
    is UiText.Plural -> pluralStringResource(resource, count, *texts(args))
    is UiText.Joined -> parts.map { it.text() }.joinToString(separator)
}

@Composable
private fun texts(args: List<Any>): Array<Any> = args.map { if (it is UiText) it.text() else it }.toTypedArray()

/** The text in the user's language, outside of Compose (a snackbar) */
suspend fun UiText.load(): String = when (this) {
    is UiText.Plain -> text
    is UiText.Resource -> getString(resource, *loaded(args))
    is UiText.Plural -> getPluralString(resource, count, *loaded(args))
    is UiText.Joined -> parts.map { it.load() }.joinToString(separator)
}

private suspend fun loaded(args: List<Any>): Array<Any> = args.map { if (it is UiText) it.load() else it }.toTypedArray()
