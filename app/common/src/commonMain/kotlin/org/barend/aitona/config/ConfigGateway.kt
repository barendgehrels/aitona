package org.barend.aitona.config

import org.barend.aitona.foundation.NetworkClient
import org.barend.aitona.foundation.ServiceSettings

interface ConfigGateway {
    /** The settings of the service (POST /config); public, so without a login */
    suspend fun config(): Result<ServiceConfig>
}

class CloudConfigGateway : ConfigGateway {
    override suspend fun config(): Result<ServiceConfig> = NetworkClient.postJson<Unit, ServiceConfig>(PATH_CONFIG)
}
