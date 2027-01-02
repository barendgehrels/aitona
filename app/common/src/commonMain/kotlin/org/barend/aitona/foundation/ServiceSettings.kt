package org.barend.aitona.foundation

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.barend.aitona.config.ServiceConfig

/**
 * The settings of the service (POST /config), loaded once at start. Until they are loaded, the
 * defaults of core apply. The screens collect [config], so they show the change when it arrives.
 */
object ServiceSettings {
    private val state = MutableStateFlow(ServiceConfig())

    /** The settings of the service */
    val config: StateFlow<ServiceConfig> = state.asStateFlow()

    /** The largest media file in bytes */
    val maxMediaBytes: Long get() = state.value.maxMediaBytes

    fun update(config: ServiceConfig) {
        state.value = config
    }
}
