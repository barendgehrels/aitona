package org.barend.aitona.administration

import org.barend.aitona.account.PATH_UPLOAD_TOKEN
import org.barend.aitona.account.UploadTokenResponse
import org.barend.aitona.foundation.NetworkClient
import org.barend.aitona.foundation.SessionStore
import org.barend.aitona.gedcom.IMPORT_MARK_PARAMETER
import org.barend.aitona.gedcom.IMPORT_MODE_ADD
import org.barend.aitona.gedcom.IMPORT_MODE_PARAMETER
import org.barend.aitona.gedcom.ImportInfoResponse
import org.barend.aitona.gedcom.ImportResponse
import org.barend.aitona.gedcom.PATH_IMPORT

/** Importing a GEDCOM file and uploading media with the CLI, for an administrator */
interface ImportGateway {
    /** [isAddition]: adds the records of an additions file, marked [mark]; else replaces everything */
    suspend fun importGedcom(bytes: ByteArray, isAddition: Boolean, mark: String): Result<ImportResponse>

    /** Whether an import may replace all data now */
    suspend fun importInfo(): Result<ImportInfoResponse>

    /** A short-lived token for the CLI's media upload */
    suspend fun uploadToken(): Result<UploadTokenResponse>
}

class CloudImportGateway(private val session: SessionStore) : ImportGateway {
    override suspend fun importGedcom(bytes: ByteArray, isAddition: Boolean, mark: String): Result<ImportResponse> =
        session.withIdToken { idToken ->
            val parameters = buildMap {
                put(IMPORT_MARK_PARAMETER, mark)
                if (isAddition) put(IMPORT_MODE_PARAMETER, IMPORT_MODE_ADD)
            }
            NetworkClient.postBytes<ImportResponse>(PATH_IMPORT, parameters, bytes, "text/plain", idToken)
        }

    override suspend fun importInfo(): Result<ImportInfoResponse> = session.withIdToken { idToken ->
        NetworkClient.getJson<ImportInfoResponse>(PATH_IMPORT, idToken)
    }

    override suspend fun uploadToken(): Result<UploadTokenResponse> = session.withIdToken { idToken ->
        NetworkClient.postJson<Unit, UploadTokenResponse>(PATH_UPLOAD_TOKEN, idToken = idToken)
    }
}
