package org.barend.aitona.info

import org.barend.aitona.foundation.NetworkClient
import org.barend.aitona.foundation.SessionStore

interface InfoGateway {
    /** The family's information in [language] ("nl"), as Markdown; empty when there is none */
    suspend fun treeInfo(language: String): Result<String>
}

/** Every call with the user's token; in the showcase without. */
class CloudInfoGateway(private val session: SessionStore) : InfoGateway {
    override suspend fun treeInfo(language: String): Result<String> = session.withReadToken { idToken ->
        NetworkClient.postJson<TreeInfoRequest, TreeInfoResponse>(PATH_TREE_INFO, TreeInfoRequest(language), idToken)
            .map { it.markdown }
    }
}
