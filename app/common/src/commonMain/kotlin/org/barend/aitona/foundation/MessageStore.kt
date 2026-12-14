package org.barend.aitona.foundation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.jetbrains.compose.resources.StringResource

data class UserMessage(val id: Long, val text: UiText, val isError: Boolean)

/** The messages for the user, shown one by one (see https://developer.android.com/topic/architecture/ui-layer/events). */
class MessageStore {
    val messages: StateFlow<List<UserMessage>>
        field = MutableStateFlow(emptyList())

    private var nextId = 0L

    fun show(text: UiText, isError: Boolean = false) {
        messages.update { it + UserMessage(nextId++, text, isError) }
    }

    fun show(resource: StringResource, vararg args: Any, isError: Boolean = false) =
        show(UiText.Resource(resource, args.toList()), isError)

    fun show(throwable: Throwable) = show(errorText(throwable), isError = true)

    fun shown(message: UserMessage) {
        messages.update { list -> list.filterNot { it.id == message.id } }
    }
}
