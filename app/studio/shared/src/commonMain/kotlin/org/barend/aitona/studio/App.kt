package org.barend.aitona.studio

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import org.barend.aitona.account.Permission
import org.barend.aitona.foundation.MessagesScaffold
import org.barend.aitona.foundation.canPickFiles
import org.barend.aitona.navigation.MainScreen
import org.barend.aitona.tree.TreeScreen

@Composable
fun App(viewModel: StudioViewModel = viewModel { StudioViewModel() }) {
    val container = viewModel.appContainer
    MaterialTheme {
        MessagesScaffold(container.messages) { padding ->
            MainScreen("Aitona Studio", container.session, container.accounts, container.tree, container.documents, container.messages, container.refresh, Modifier.padding(padding)) { session, modifier ->
                TreeScreen(
                    container.tree, container.messages, modifier, key = "tree:${session.email}", refresh = container.refresh,
                    canEdit = Permission.EDIT in session.permissions,
                    canUploadMedia = Permission.UPLOAD_MEDIA in session.permissions && canPickFiles,
                )
            }
        }
    }
}
