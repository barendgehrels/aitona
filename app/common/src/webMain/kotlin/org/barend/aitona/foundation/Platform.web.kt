package org.barend.aitona.foundation

import js.typedarrays.toByteArray
import web.blob.arrayBuffer
import web.events.EventHandler
import web.html.InputType
import web.html.file as fileInput
import web.storage.localStorage

actual fun reachableUrl(url: String): String = url

actual fun log(message: String) {
    println(message)
}

/**
 * The browser's localStorage, not cookies (which travel with every request). The names start with
 * the app's, because both apps may run on one origin, such as localhost while developing.
 */
private class BrowserKeyValueStore(private val prefix: String) : KeyValueStore {
    override suspend fun get(name: String): String? = localStorage.getItem("$prefix$name")

    override suspend fun set(name: String, value: String) {
        localStorage.setItem("$prefix$name", value)
    }
}

actual fun platformStore(appName: String): KeyValueStore = BrowserKeyValueStore("aitona-$appName.")

actual val canSaveFiles: Boolean = true

/** A download: the browser saves it in its downloads folder (or asks where) */
@OptIn(ExperimentalWasmJsInterop::class)
actual suspend fun saveTextFile(name: String, text: String): String? {
    val blob = web.blob.Blob(js.array.jsArrayOf(text.toJsString()))
    val url = web.url.URL.createObjectURL(blob)
    val link = web.dom.document.createElement(web.html.HtmlTagName.a)
    link.href = url
    link.download = name
    web.dom.document.body.appendChild(link)
    link.click()
    link.remove()
    web.url.URL.revokeObjectURL(url)
    return name
}

actual val canPickFiles: Boolean = true

/** The browser's file chooser, through a hidden file input */
actual suspend fun pickFile(): PickedFile? {
    val input = web.dom.document.createElement(web.html.HtmlTagName.input)
    input.type = InputType.fileInput
    val file = kotlinx.coroutines.suspendCancellableCoroutine<web.file.File?> { continuation ->
        input.onchange = EventHandler { if (continuation.isActive) continuation.resume(input.files?.item(0)) { _, _, _ -> } }
        input.oncancel = EventHandler { if (continuation.isActive) continuation.resume(null) { _, _, _ -> } }
        input.click()
    } ?: return null
    val buffer = file.arrayBuffer()
    return PickedFile(file.name, js.typedarrays.Int8Array(buffer).toByteArray())
}
