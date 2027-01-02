package org.barend.aitona.foundation

import androidx.compose.ui.Modifier

// The platform-dependent parts of the app. Each is implemented once per platform:
// Platform.android.kt, Platform.ios.kt, Platform.jvm.kt, Platform.web.kt, and nonWebMain for the save dialog.
// The local storage (platformStore) is in LocalStorage.kt.

/**
 * The URL as the app can reach it. On the Android emulator, localhost is the emulator itself:
 * the development machine is 10.0.2.2. Elsewhere the URL stays as it is.
 */
expect fun reachableUrl(url: String): String

/** Logs a line where the platform shows it (logcat, the console, NSLog). */
expect fun log(message: String)

/**
 * Saves [text] (UTF-8) as a file, [name] suggested: a save dialog (FileKit) on the phones and the
 * desktop, a download in the browser. The name of the saved file, for a message; null when the
 * user cancelled.
 */
expect suspend fun saveTextFile(name: String, text: String): String?

/**
 * Accepts files dropped on the element: the desktop and the browser. [onDrop] gets the files; on
 * the phones there is no drag and drop, and the modifier does nothing.
 */
expect fun Modifier.fileDrop(onDrop: (List<DroppedFile>) -> Unit): Modifier
