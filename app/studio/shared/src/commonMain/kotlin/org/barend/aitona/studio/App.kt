package org.barend.aitona.studio

import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import org.barend.aitona.account.Permission
import org.barend.aitona.administration.ImportButtons
import org.barend.aitona.foundation.MessagesScaffold
import org.barend.aitona.navigation.MainScreen
import org.barend.aitona.tree.TreeScreen
import org.barend.aitona.users.UsersSection
import org.barend.aitona.foundation.DateDisplayLanguage

@Composable
fun App(viewModel: StudioViewModel = viewModel { StudioViewModel() }) {
    val container = viewModel.appContainer
    MaterialTheme {
        DateDisplayLanguage()
        MessagesScaffold(container.messages) { padding ->
            MainScreen(
                "Aitona Studio", container.session, container.accounts, container.tree, container.documents, container.info, container.messages, container.refresh,
                Modifier.padding(padding),
                storage = container.localStorage,
                users = { session ->
                    if (Permission.MANAGE_USERS in session.permissions) {
                        { modifier -> UsersSection(container.users, container.messages, session.email, modifier) }
                    } else null
                },
                gedcomActions = { session ->
                    if (Permission.MANAGE_USERS in session.permissions) {
                        ImportButtons(container.imports, container.messages, container.refresh, key = session.email)
                    }
                },
            ) { session, modifier ->
                TreeScreen(
                    container.tree, container.messages, modifier, key = "tree:${session.email}", refresh = container.refresh,
                    storage = container.localStorage,
                    canEdit = Permission.EDIT in session.permissions,
                    canUploadMedia = Permission.UPLOAD_MEDIA in session.permissions,
                )
            }
        }
    }
}
