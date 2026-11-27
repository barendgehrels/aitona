package org.barend.aitona.foundation

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.drop
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

/** One Reload, in the settings, for every part that loads from the service (the tree, the documents) */
class RefreshSignal {
    private val count = MutableStateFlow(0)
    val requests: StateFlow<Int> = count

    fun request() = count.update { it + 1 }
}

/** Calls [reload] on each request after now: a part loads by itself when it starts */
fun RefreshSignal?.onRequest(scope: CoroutineScope, reload: () -> Unit) {
    val requests = this?.requests ?: return
    scope.launch { requests.drop(1).collect { reload() } }
}
