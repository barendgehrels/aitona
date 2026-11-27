package org.barend.aitona.foundation

import org.barend.aitona.resources.Res
import org.barend.aitona.resources.dialog_save
import org.barend.aitona.resources.dialog_choose_file
import org.jetbrains.compose.resources.getString
import java.io.File

actual fun reachableUrl(url: String): String = url

actual fun log(message: String) {
    println(message)
}

/** In ~/.aitona, one file per app. */
actual fun platformStore(appName: String): KeyValueStore {
    val folder = File(System.getProperty("user.home"), ".aitona").apply { mkdirs() }
    return DataStoreKeyValueStore.at(File(folder, dataStoreFileName(appName)).absolutePath)
}

actual val canSaveFiles: Boolean = true

/** The native save dialog (modal: it runs on the UI thread), then the file written on an IO thread */
actual suspend fun saveTextFile(name: String, text: String): String? {
    val dialog = java.awt.FileDialog(null as java.awt.Frame?, getString(Res.string.dialog_save), java.awt.FileDialog.SAVE).apply {
        file = name
        isVisible = true
    }
    val directory = dialog.directory ?: return null
    val chosen = dialog.file ?: return null
    val target = File(directory, chosen)
    kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { target.writeText(text, Charsets.UTF_8) }
    return target.absolutePath
}

actual val canPickFiles: Boolean = true

/** The native open dialog (modal: it runs on the UI thread), then the file read on an IO thread */
actual suspend fun pickFile(): PickedFile? {
    val dialog = java.awt.FileDialog(null as java.awt.Frame?, getString(Res.string.dialog_choose_file), java.awt.FileDialog.LOAD).apply {
        isVisible = true
    }
    val directory = dialog.directory ?: return null
    val chosen = dialog.file ?: return null
    val source = File(directory, chosen)
    val bytes = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { source.readBytes() }
    return PickedFile(source.name, bytes)
}
