package org.barend.aitona.foundation

import androidx.compose.foundation.draganddrop.dragAndDropTarget
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draganddrop.DragAndDropEvent
import androidx.compose.ui.draganddrop.DragAndDropTarget
import androidx.compose.ui.draganddrop.awtTransferable
import java.awt.datatransfer.DataFlavor
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

actual fun reachableUrl(url: String): String = url

actual fun log(message: String) {
    println(message)
}

/** In ~/.aitona, one file per app. */
actual fun platformStore(appName: String): KeyValueStore {
    val folder = File(System.getProperty("user.home"), ".aitona").apply { mkdirs() }
    return DataStoreKeyValueStore.at(File(folder, dataStoreFileName(appName)).absolutePath)
}

/** Files dragged from the file manager onto the window */
@OptIn(ExperimentalComposeUiApi::class)
actual fun Modifier.fileDrop(onDrop: (List<DroppedFile>) -> Unit): Modifier = dragAndDropTarget(
    shouldStartDragAndDrop = { event -> event.awtTransferable.isDataFlavorSupported(DataFlavor.javaFileListFlavor) },
    target = object : DragAndDropTarget {
        override fun onDrop(event: DragAndDropEvent): Boolean {
            val files = runCatching { event.awtTransferable.getTransferData(DataFlavor.javaFileListFlavor) as List<*> }
                .getOrNull()
                ?.filterIsInstance<File>()
                ?.filter { it.isFile }
                .orEmpty()
            if (files.isEmpty()) return false
            onDrop(files.map { file -> DroppedFile(file.name, file.length()) { withContext(Dispatchers.IO) { file.readBytes() } } })
            return true
        }
    },
)
