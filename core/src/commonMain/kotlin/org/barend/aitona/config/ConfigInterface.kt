package org.barend.aitona.config

import kotlinx.serialization.Serializable
import org.barend.aitona.person.MAX_MEDIA_BYTES

// The settings of the service that the apps need, from the vars of wrangler.jsonc. Public: no
// login, and no secrets.
//   POST /config   the settings, as ServiceConfig

const val PATH_CONFIG = "config"

/**
 * The answer of POST /config. A new setting is a new property with a default (the value without the
 * var), so an app of an older version still reads the answer.
 */
@Serializable
data class ServiceConfig(
    val maxMediaBytes: Long = MAX_MEDIA_BYTES,
)
