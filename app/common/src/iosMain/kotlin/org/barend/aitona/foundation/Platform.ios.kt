package org.barend.aitona.foundation

import kotlinx.cinterop.ExperimentalForeignApi
import platform.Foundation.NSApplicationSupportDirectory
import platform.Foundation.NSFileManager
import platform.Foundation.NSLog
import platform.Foundation.NSNumber
import platform.Foundation.NSURL
import platform.Foundation.NSURLIsExcludedFromBackupKey
import platform.Foundation.NSUserDomainMask

actual fun reachableUrl(url: String): String = url

// Never NSLog("%@", message): Kotlin/Native passes a String in a vararg as a C string, which crashes
actual fun log(message: String) {
    NSLog(message.replace("%", "%%"))
}

/** In Application Support, not in Documents, and excluded from backups: it holds the tokens. */
@OptIn(ExperimentalForeignApi::class)
actual fun platformStore(appName: String): KeyValueStore {
    val fileManager = NSFileManager.defaultManager
    val folder: NSURL = checkNotNull(
        fileManager.URLForDirectory(NSApplicationSupportDirectory, NSUserDomainMask, null, true, null)
    ) { "No Application Support folder" }
    fileManager.createDirectoryAtURL(folder, withIntermediateDirectories = true, attributes = null, error = null)
    folder.setResourceValue(NSNumber(bool = true), forKey = NSURLIsExcludedFromBackupKey, error = null)
    val path = checkNotNull(folder.URLByAppendingPathComponent(dataStoreFileName(appName))?.path)
    return DataStoreKeyValueStore.at(path)
}

actual val canSaveFiles: Boolean = false

actual suspend fun saveTextFile(name: String, text: String): String? = null

actual val canPickFiles: Boolean = false

actual suspend fun pickFile(): PickedFile? = null
