package org.barend.aitona.documents

import org.barend.aitona.foundation.NetworkClient
import org.barend.aitona.foundation.SessionStore

interface DocumentsGateway {
    /** The folders and documents */
    suspend fun documents(): Result<DocumentsIndex>

    /** A short-lived URL of the document at [path], to open outside the app */
    suspend fun link(path: String): Result<String>
}

/** Every call with the user's token. */
class CloudDocumentsGateway(private val session: SessionStore) : DocumentsGateway {
    override suspend fun documents(): Result<DocumentsIndex> = session.withIdToken { idToken ->
        NetworkClient.postJson<Unit, DocumentsIndex>(PATH_DOCUMENTS, idToken = idToken)
    }

    override suspend fun link(path: String): Result<String> = session.withIdToken { idToken ->
        NetworkClient.postJson<DocumentLinkRequest, DocumentLinkResponse>(PATH_DOCUMENTS_LINK, DocumentLinkRequest(path), idToken)
            .map { it.url }
    }
}
