package org.barend.aitona.viewer

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import org.barend.aitona.foundation.MessagesScaffold
import org.barend.aitona.navigation.MainScreen
import org.barend.aitona.tree.TreeScreen
import org.barend.aitona.foundation.DateDisplayLanguage

@Composable
fun App(viewModel: ViewerViewModel = viewModel { ViewerViewModel() }) {
    val container = viewModel.appContainer
    MaterialTheme {
        DateDisplayLanguage()
        MessagesScaffold(container.messages) { padding ->
            MainScreen("Aitona Viewer", container.session, container.accounts, container.tree, container.documents, container.info, container.messages, container.refresh, Modifier.padding(padding),
                storage = container.localStorage,
            ) { session, modifier ->
                TreeScreen(container.tree, container.messages, modifier, key = "tree:${session.email}", refresh = container.refresh, storage = container.localStorage)
            }
        }
    }
}
