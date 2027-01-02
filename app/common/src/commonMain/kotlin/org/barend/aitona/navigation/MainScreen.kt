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
import org.barend.aitona.foundation.ServiceSettings
import org.barend.aitona.foundation.SessionStore
import org.barend.aitona.info.InfoGateway
import org.barend.aitona.info.InfoScreen
import org.barend.aitona.settings.SettingsScreen
import org.barend.aitona.tree.RelationLink
import org.barend.aitona.tree.TreeGateway
import org.barend.aitona.tree.treeViewModel
import org.barend.aitona.foundation.LocalStorage
import org.barend.aitona.charts.ChartsScreen

/**
 * Both apps: the tree, the documents, the info and the settings, with the navigation between
 * them. Without a session, only the info and the settings, where the user logs in. [tree]
 * differs per app (the Studio can edit); it gets the session, to show menus by permission and
 * to key its state by user. In the showcase ([SessionStore.isPublic]) everything without login,
 * and no account at all.
 */
@Composable
fun MainScreen(
    appTitle: String,
    session: SessionStore,
    accounts: AccountGateway,
    gateway: TreeGateway,
    documents: DocumentsGateway,
    info: InfoGateway,
    messages: MessageStore,
    /** The Reload of the settings, also for the tree */
    refresh: RefreshSignal,
    modifier: Modifier = Modifier,
    /** To continue where the user was: the tree's place and the chart */
    storage: LocalStorage? = null,
    accountViewModel: AccountViewModel = viewModel { AccountViewModel(accounts, session, messages) },
    /** A settings tab for a logged in user, null without one: the Studio's users, for an administrator */
    users: (Session) -> (@Composable (Modifier) -> Unit)? = { null },
    /** Beside "Export GEDCOM", for a logged in user: the Studio's import */
    gedcomActions: @Composable (Session) -> Unit = {},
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
    val isPublic = session.isPublic
    val canRead = isLoggedIn || isPublic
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
    // The settings of the service: without documents (HAS_DOCUMENTS), that part is left out
    val config by ServiceSettings.config.collectAsState()
    val destinations = Destination.entries.filter { it != Destination.Documents || config.hasDocuments }
    val shown = if (selected !in destinations) Destination.Tree else selected
    val active = if (canRead || !shown.needsLogin) shown else Destination.Settings
    // Each part keeps its own state (scrolling, the narrow layout's details) while another is shown
    val saveableState = rememberSaveableStateHolder()
    // The view models of the user (keyed by email too) end when they log out
    SessionViewModels(current.email.orEmpty()) {
        AppNavigation(
            active,
            onSelect = { selected = it },
            modifier = modifier,
            destinations = destinations,
            isEnabled = { canRead || !it.needsLogin },
        ) { contentModifier ->
            saveableState.SaveableStateProvider("${active.name}:${current.email}") {
                when (active) {
                    Destination.Tree -> tree(current, contentModifier)
                    Destination.Charts -> ChartsScreen(treeViewModel(gateway, messages, "tree:${current.email}", refresh, storage), contentModifier)
                    Destination.Documents -> DocumentsScreen(documents, messages, contentModifier, key = "documents:${current.email}", refresh = refresh)
                    Destination.Info -> InfoScreen(info, messages, contentModifier, key = "info:${current.email}", refresh = refresh)
                    Destination.Settings -> {
                        // The export of a branch is around the person selected in the tree (the tree's state, as the Charts')
                        val treeState = treeViewModel(gateway, messages, "tree:${current.email}", refresh, storage)
                            .treeUiState.collectAsState().value
                        val selectedPerson = treeState.relations?.individual?.takeIf { it.id == treeState.selectedRow?.individualId }
                        if (isPublic) {
                            SettingsScreen(
                                gateway, messages, contentModifier, key = "settings:public",
                                onReload = refresh::request, selectedPerson = selectedPerson,
                            )
                        } else if (!isLoggedIn) {
                            LoginContent(
                                appTitle, accountUiState, accountViewModel.email, accountViewModel.password,
                                accountViewModel::onAction, contentModifier,
                            )
                        } else {
                            SettingsScreen(
                                gateway, messages, contentModifier, key = "settings:${current.email}",
                                account = { AccountSection(
                                    current, accountUiState, accountViewModel.currentPassword, accountViewModel.newPassword,
                                    accountViewModel::onAction,
                                ) },
                                users = users(current),
                                gedcomActions = { gedcomActions(current) },
                                onReload = refresh::request,
                                selectedPerson = selectedPerson,
                            )
                        }
                    }
                }
            }
        }
    }
}
