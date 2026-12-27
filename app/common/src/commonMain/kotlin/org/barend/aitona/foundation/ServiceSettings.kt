package org.barend.aitona.foundation

import org.barend.aitona.config.ServiceConfig
import org.barend.aitona.person.MAX_MEDIA_BYTES

/**
 * The settings of the service (POST /config), loaded once at start. Until they are loaded, the
 * defaults of core apply.
 */
object ServiceSettings {
    /** The largest media file in bytes */
    var maxMediaBytes: Long = MAX_MEDIA_BYTES
        private set

    fun update(config: ServiceConfig) {
        maxMediaBytes = config.maxMediaBytes
    }
}
