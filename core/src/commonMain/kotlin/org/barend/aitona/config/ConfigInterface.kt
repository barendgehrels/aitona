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
    /** false: no notes in the apps (the notes tab is hidden) */
    val hasNotes: Boolean = true,
    /** false: no sources in the apps (the sources tab is hidden) */
    val hasSources: Boolean = true,
    /** false: no documents in the apps (the documents icon is hidden) */
    val hasDocuments: Boolean = true,
    /** false: no GEDCOM export or import in the apps */
    val hasGedcom: Boolean = true,
)
