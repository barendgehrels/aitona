package org.barend.aitona.foundation

import io.github.vinceglb.filekit.FileKit
import io.github.vinceglb.filekit.dialogs.openFilePicker
import io.github.vinceglb.filekit.name
import io.github.vinceglb.filekit.readBytes

/** A file the user chose: its name (without folders) and its contents */
class PickedFile(val name: String, val bytes: ByteArray)

/**
 * A file dropped on the app (desktop, browser). Its bytes are read only when they are needed, so a
 * batch of large images is not all in memory at once.
 */
class DroppedFile(val name: String, val byteCount: Long, val readBytes: suspend () -> ByteArray)

/**
 * The system file picker (FileKit): a dialog on the desktop, the file chooser in the browser, the
 * document picker on the phones. Null when the user cancelled. Android needs FileKit.init(activity).
 */
suspend fun pickFile(): PickedFile? {
    val file = FileKit.openFilePicker() ?: return null
    return PickedFile(file.name, file.readBytes())
}
