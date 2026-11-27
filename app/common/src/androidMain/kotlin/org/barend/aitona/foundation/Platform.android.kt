package org.barend.aitona.foundation

import android.annotation.SuppressLint
import android.content.Context

// The application context, for the storage path. Set once by MainActivity, before the app starts.
@SuppressLint("StaticFieldLeak")
private var appContext: Context? = null

fun initAndroidPlatform(context: Context) {
    appContext = context.applicationContext
}

actual fun reachableUrl(url: String): String =
    url.replace("://localhost", "://10.0.2.2").replace("://127.0.0.1", "://10.0.2.2")

actual fun log(message: String) {
    android.util.Log.i("Aitona", message)
}

/** In the app's own files; the manifest keeps them out of backups (allowBackup="false"). */
actual fun platformStore(appName: String): KeyValueStore {
    val context = checkNotNull(appContext) { "initAndroidPlatform(context) was not called" }
    return DataStoreKeyValueStore.at(context.filesDir.resolve(dataStoreFileName(appName)).absolutePath)
}

actual val canSaveFiles: Boolean = false

actual suspend fun saveTextFile(name: String, text: String): String? = null

actual val canPickFiles: Boolean = false

actual suspend fun pickFile(): PickedFile? = null
