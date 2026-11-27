package org.barend.aitona.navigation

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import org.barend.aitona.account.AccountGateway
import org.barend.aitona.account.AccountSection
import org.barend.aitona.account.AccountViewModel
import org.barend.aitona.account.LoginContent
import org.barend.aitona.documents.DocumentsGateway
import org.barend.aitona.documents.DocumentsScreen
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.RefreshSignal
import org.barend.aitona.foundation.Session
import org.barend.aitona.foundation.SessionStore
import org.barend.aitona.info.InfoScreen
import org.barend.aitona.settings.SettingsScreen
import org.barend.aitona.tree.TreeGateway

/**
 * Both apps: the tree, the documents, the info and the settings, with the navigation between
 * them. Without a session, only the info and the settings, where the user logs in. [tree]
 * differs per app (the Studio can edit); it gets the session, to show menus by permission and
 * to key its state by user.
 */
@Composable
fun MainScreen(
    appTitle: String,
    session: SessionStore,
    accounts: AccountGateway,
    gateway: TreeGateway,
    documents: DocumentsGateway,
    messages: MessageStore,
    /** The Reload of the settings, also for the tree */
    refresh: RefreshSignal,
    modifier: Modifier = Modifier,
    accountViewModel: AccountViewModel = viewModel { AccountViewModel(accounts, session, messages) },
    tree: @Composable (Session, Modifier) -> Unit,
) {
    val isRestored by session.isRestored.collectAsState()
    val current by session.session.collectAsState()
    val accountUiState by accountViewModel.accountUiState.collectAsState()
    if (!isRestored) {
        Box(modifier.fillMaxSize())   // a moment at startup: neither the login nor the tree
        return
    }
    val isLoggedIn = current.hasSession
    var selected by rememberSaveable { mutableStateOf(Destination.Tree) }
    // Logged in after being logged out: to the tree, not staying on the settings
    var wasLoggedOut by remember { mutableStateOf(false) }
    LaunchedEffect(isLoggedIn) {
        if (!isLoggedIn) {
            wasLoggedOut = true
        } else if (wasLoggedOut) {
            wasLoggedOut = false
            selected = Destination.Tree
        }
    }
    // A part that needs a login, without one: the settings, to log in, without forgetting it
    val active = if (isLoggedIn || !selected.needsLogin) selected else Destination.Settings
    // Each part keeps its own state (scrolling, the narrow layout's details) while another is shown
    val saveableState = rememberSaveableStateHolder()
    AppNavigation(
        active,
        onSelect = { selected = it },
        modifier = modifier,
        isEnabled = { isLoggedIn || !it.needsLogin },
    ) { contentModifier ->
        saveableState.SaveableStateProvider("${active.name}:${current.email}") {
            when (active) {
                Destination.Tree -> tree(current, contentModifier)
                Destination.Documents -> DocumentsScreen(documents, messages, contentModifier, key = "documents:${current.email}", refresh = refresh)
                Destination.Info -> InfoScreen(contentModifier)
                Destination.Settings ->
                    if (!isLoggedIn) {
                        LoginContent(appTitle, accountUiState, accountViewModel::onAction, contentModifier)
                    } else {
                        SettingsScreen(
                            gateway, messages, contentModifier, key = "settings:${current.email}",
                            account = { AccountSection(current, accountUiState, accountViewModel::onAction) },
                            onReload = refresh::request,
                        )
                    }
            }
        }
    }
}
