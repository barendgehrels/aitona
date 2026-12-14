package org.barend.aitona.foundation

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.error_edit_conflict
import org.barend.aitona.resources.error_permission
import org.barend.aitona.resources.error_service_unavailable
import org.barend.aitona.resources.error_too_many_requests
import org.barend.aitona.resources.message_log_in_first
import org.barend.aitona.resources.message_service_refused
import org.barend.aitona.resources.message_service_unreachable

/**
 * The text for a failed call, in the user's language: decided on the code, never on the
 * service's message, which is English. The service's message only for a code without a text.
 */
fun errorText(error: Throwable): UiText = when (error) {
    is NotLoggedInException -> uiText(Res.string.message_log_in_first)
    is ApiException -> when {
        error.code == ERROR_CODE_TOO_MANY_REQUESTS -> uiText(Res.string.error_too_many_requests)
        error.code == ERROR_CODE_EDIT_CONFLICT -> uiText(Res.string.error_edit_conflict)
        error.code == ERROR_CODE_PERMISSION -> uiText(Res.string.error_permission)
        error.status == 503 -> uiText(Res.string.error_service_unavailable)
        else -> uiText(Res.string.message_service_refused, error.message.orEmpty(), error.status)
    }
    else -> uiText(Res.string.message_service_unreachable, error.message ?: error::class.simpleName.orEmpty())
}

/** Whether [error] says that the data changed since the app loaded it: the app loads it again */
fun isEditConflict(error: Throwable): Boolean = error is ApiException && error.code == ERROR_CODE_EDIT_CONFLICT
