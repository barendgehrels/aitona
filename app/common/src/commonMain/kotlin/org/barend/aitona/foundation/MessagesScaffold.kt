package org.barend.aitona.foundation

import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember

/** The frame of both apps: the content, and the first message of [messages] in a snackbar. */
@Composable
fun MessagesScaffold(messages: MessageStore, content: @Composable (PaddingValues) -> Unit) {
    val snackbarHostState = remember { SnackbarHostState() }
    val queue by messages.messages.collectAsState()
    val first = queue.firstOrNull()
    LaunchedEffect(first?.id) {
        if (first != null) {
            snackbarHostState.showSnackbar(first.text.load())
            messages.shown(first)
        }
    }
    Scaffold(
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = if (first?.isError == true) MaterialTheme.colorScheme.errorContainer
                    else MaterialTheme.colorScheme.inverseSurface,
                    contentColor = if (first?.isError == true) MaterialTheme.colorScheme.onErrorContainer
                    else MaterialTheme.colorScheme.inverseOnSurface,
                )
            }
        },
        content = content,
    )
}
