package org.barend.aitona.foundation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.message_log_in_first
import org.barend.aitona.resources.message_service_refused
import org.barend.aitona.resources.message_service_unreachable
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

    fun show(throwable: Throwable) {
        val text = when (throwable) {
            is NotLoggedInException -> uiText(Res.string.message_log_in_first)
            is ApiException -> uiText(Res.string.message_service_refused, throwable.message.orEmpty(), throwable.status)
            else -> uiText(Res.string.message_service_unreachable, throwable.message ?: throwable::class.simpleName.orEmpty())
        }
        show(text, isError = true)
    }

    fun shown(message: UserMessage) {
        messages.update { list -> list.filterNot { it.id == message.id } }
    }
}
