package org.barend.aitona.viewer

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import org.barend.aitona.account.AccountGateway
import org.barend.aitona.account.CloudAccountGateway
import org.barend.aitona.config.CloudConfigGateway
import org.barend.aitona.config.ConfigGateway
import org.barend.aitona.documents.CloudDocumentsGateway
import org.barend.aitona.documents.DocumentsGateway
import org.barend.aitona.info.CloudInfoGateway
import org.barend.aitona.info.InfoGateway
import org.barend.aitona.foundation.CloudSessionGateway
import org.barend.aitona.foundation.Configuration
import org.barend.aitona.foundation.RefreshSignal
import org.barend.aitona.foundation.LocalStorage
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.ServiceSettings
import org.barend.aitona.foundation.SessionStore
import org.barend.aitona.foundation.platformStore
import org.barend.aitona.tree.CloudTreeGateway
import org.barend.aitona.tree.TreeGateway

/** All wiring, in one place: the stores and one gateway per feature. The showcase build reads without login. */
class AppContainer(scope: CoroutineScope) {
    val localStorage = LocalStorage(platformStore("viewer"))
    val messages = MessageStore()
    val refresh = RefreshSignal()
    val session = SessionStore(CloudSessionGateway(), messages, localStorage, scope, isPublic = Configuration.isViewerPublic)
    val accounts: AccountGateway = CloudAccountGateway(session)
    val tree: TreeGateway = CloudTreeGateway(session)
    val documents: DocumentsGateway = CloudDocumentsGateway(session)
    val info: InfoGateway = CloudInfoGateway(session)
    val config: ConfigGateway = CloudConfigGateway()

    init {
        // The parts shown and the limits of the uploads; the defaults until this answers
        scope.launch { config.config().onSuccess { ServiceSettings.update(it) } }
    }
}

/** Owns the container, so the stores live as long as the app. */
class ViewerViewModel : ViewModel() {
    val appContainer = AppContainer(viewModelScope)
}
