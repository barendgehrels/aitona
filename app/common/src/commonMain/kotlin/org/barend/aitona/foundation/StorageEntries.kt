package org.barend.aitona.foundation

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.barend.aitona.charts.ChartTab
import org.barend.aitona.charts.FAMILY_GENERATION_CHOICE
import org.barend.aitona.charts.FAMILY_GENERATIONS
import org.barend.aitona.tree.NodeText

object StorageEntries {
    /**
     * The session: only what continues it. The name and the permissions come with the refresh at
     * startup, so nothing on the device says what the user may do.
     */
    val SESSION = StorageEntry<Session>(
        name = "session",
        serialize = { storageJson.encodeToString(StoredSession(it.idToken, it.refreshToken, it.email)) },
        deserialize = { text -> storageJson.decodeFromString<StoredSession>(text).let { Session(it.idToken, it.refreshToken, it.email) } },
    )

    /** Where the user was, to continue there: the individual selected in the tree */
    val INDIVIDUAL = StorageEntry<Int>("individual", { it.toString() }, { it.toInt() })

    /** What the nodes of the tree show */
    val NODE_TEXT = enumEntry<NodeText>("node_text")

    /** The chart shown */
    val CHART = enumEntry<ChartTab>("chart")

    /** The generations shown in the family chart; a value out of the choice starts with the default */
    val GENERATIONS = StorageEntry<Int>("family_generations", { it.toString() }, { it.toInt().takeIf { n -> n in FAMILY_GENERATION_CHOICE } ?: FAMILY_GENERATIONS })
}

@Serializable
private data class StoredSession(val idToken: String? = null, val refreshToken: String? = null, val email: String? = null)

private val storageJson = Json { ignoreUnknownKeys = true }

/** An enum by its name; a renamed constant no longer reads, and the app starts with its default */
private inline fun <reified T : Enum<T>> enumEntry(name: String) = StorageEntry<T>(name, { it.name }, { enumValueOf<T>(it) })
