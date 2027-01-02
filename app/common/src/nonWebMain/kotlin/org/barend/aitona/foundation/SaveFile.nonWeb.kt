package org.barend.aitona.foundation

import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.openFileSaver
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.writeString

/**
 * FileKit's save dialog: the document picker on the phones (the file is created where the user
 * says), the native save dialog on the desktop. Shared by Android, iOS and the desktop.
 */
actual suspend fun saveTextFile(name: String, text: String): String? {
    val file = FileKit.openFileSaver(
        suggestedName = name.substringBeforeLast('.'),
        defaultExtension = name.substringAfterLast('.', "").ifEmpty { null },
    ) ?: return null
    file.writeString(text)
    return file.name
}
