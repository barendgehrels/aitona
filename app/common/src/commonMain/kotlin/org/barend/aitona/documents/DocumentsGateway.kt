package org.barend.aitona.documents

import org.barend.aitona.foundation.NetworkClient
import org.barend.aitona.foundation.SessionStore

interface DocumentsGateway {
    /** The folders and documents, with the titles in [language] ("nl") where the index has them */
    suspend fun documents(language: String): Result<DocumentsIndex>

    /** A short-lived URL of the document at [path], to open outside the app */
    suspend fun link(path: String): Result<String>
}

/** Every call with the user's token; in the showcase without. */
class CloudDocumentsGateway(private val session: SessionStore) : DocumentsGateway {
    override suspend fun documents(language: String): Result<DocumentsIndex> = session.withReadToken { idToken ->
        NetworkClient.postJson<DocumentsRequest, DocumentsIndex>(PATH_DOCUMENTS, DocumentsRequest(language), idToken)
    }

    override suspend fun link(path: String): Result<String> = session.withReadToken { idToken ->
        NetworkClient.postJson<DocumentLinkRequest, DocumentLinkResponse>(PATH_DOCUMENTS_LINK, DocumentLinkRequest(path), idToken)
            .map { it.url }
    }
}
