package org.barend.aitona.foundation

import kotlinx.serialization.json.Json

object StorageEntries {
    val SESSION = jsonEntry<Session>("session")
}

private val storageJson = Json { ignoreUnknownKeys = true }

private inline fun <reified T> jsonEntry(name: String) = StorageEntry<T>(
    name = name,
    serialize = { storageJson.encodeToString(it) },
    deserialize = { storageJson.decodeFromString(it) },
)
