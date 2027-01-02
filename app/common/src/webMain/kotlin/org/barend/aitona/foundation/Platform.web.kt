package org.barend.aitona.foundation

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.domDataTransferOrNull
import js.typedarrays.toByteArray
import kotlin.js.unsafeCast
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

/** Files dragged from the file manager onto the page (the browser's DataTransfer) */
@OptIn(ExperimentalComposeUiApi::class)
actual fun Modifier.fileDrop(onDrop: (List<DroppedFile>) -> Unit): Modifier = dragAndDropTarget(
    shouldStartDragAndDrop = { true },   // the file list is empty while dragging: checked on the drop
    target = object : DragAndDropTarget {
        override fun onDrop(event: DragAndDropEvent): Boolean {
            val list = event.transferData?.domDataTransferOrNull?.files ?: return false
            // The same JS File objects, with the newer wrapper types (size, arrayBuffer)
            val files = buildList { for (index in 0 until list.length) list.item(index)?.let { add(it.unsafeCast<web.file.File>()) } }
            if (files.isEmpty()) return false
            onDrop(files.map { file ->
                DroppedFile(file.name, file.size.toLong()) {
                    js.typedarrays.Int8Array(file.arrayBuffer()).toByteArray()
                }
            })
            return true
        }
    },
)
