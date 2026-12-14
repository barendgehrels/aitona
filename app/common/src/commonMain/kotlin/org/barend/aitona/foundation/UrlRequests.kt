package org.barend.aitona.foundation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.platform.LocalUriHandler
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.receiveAsFlow

/**
 * The URLs a view model asks to open outside the app, each once. The screen opens them with its
 * own UriHandler (OpenRequestedUrls), so that the view model keeps none: on Android that of an
 * Activity which a rotation ended.
 */
class UrlRequests {
    private val channel = Channel<String>(Channel.BUFFERED)

    val urls: Flow<String> = channel.receiveAsFlow()

    fun open(url: String) {
        channel.trySend(url)
    }
}

/** Opens what [requests] asks, with the current UriHandler; a failure is a message */
@Composable
fun OpenRequestedUrls(requests: UrlRequests, messages: MessageStore) {
    val uriHandler by rememberUpdatedState(LocalUriHandler.current)
    LaunchedEffect(requests) {
        requests.urls.collect { url -> runCatching { uriHandler.openUri(url) }.onFailure { messages.show(it) } }
    }
}
