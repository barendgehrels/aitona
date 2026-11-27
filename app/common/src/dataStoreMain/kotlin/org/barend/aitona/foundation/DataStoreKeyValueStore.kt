package org.barend.aitona.foundation

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.flow.first
import okio.Path.Companion.toPath

/** The file name of the app [appName]; it holds the session's tokens, so it stays out of backups. */
fun dataStoreFileName(appName: String) = "aitona-$appName.preferences_pb"

/** DataStore, once, for Android, iOS and the desktop. Each platform gives only the path. */
class DataStoreKeyValueStore private constructor(private val dataStore: DataStore<Preferences>) : KeyValueStore {
    override suspend fun get(name: String): String? = dataStore.data.first()[stringPreferencesKey(name)]

    override suspend fun set(name: String, value: String) {
        dataStore.edit { it[stringPreferencesKey(name)] = value }
    }

    companion object {
        // DataStore allows one instance per file in a process; an app container can be made again
        // (Android: the activity finished, the process stayed)
        private val stores = mutableMapOf<String, DataStoreKeyValueStore>()

        fun at(path: String): DataStoreKeyValueStore = stores.getOrPut(path) {
            DataStoreKeyValueStore(PreferenceDataStoreFactory.createWithPath(produceFile = { path.toPath() }))
        }
    }
}
