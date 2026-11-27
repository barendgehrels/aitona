package org.barend.aitona.foundation

/**
 * The URL as the app can reach it. On the Android emulator, localhost is the emulator itself:
 * the development machine is 10.0.2.2. Elsewhere the URL stays as it is.
 */
expect fun reachableUrl(url: String): String

/** Logs a line where the platform shows it (logcat, the console, NSLog). */
expect fun log(message: String)

/** Whether the app can save a file where the user wants (desktop, browser); not yet on phones */
expect val canSaveFiles: Boolean

/**
 * Saves [text] (UTF-8) as a file, [name] suggested: a save dialog on the desktop, a download in the
 * browser. Where it went, for a message; null when the user cancelled, or on a phone.
 */
expect suspend fun saveTextFile(name: String, text: String): String?

/** A file the user chose: its name (without folders) and its contents */
class PickedFile(val name: String, val bytes: ByteArray)

/** Whether the app can let the user choose a file (desktop, browser); not yet on phones */
expect val canPickFiles: Boolean

/** An open dialog on the desktop, the file chooser in the browser; null when cancelled, or on a phone */
expect suspend fun pickFile(): PickedFile?
