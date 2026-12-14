package org.barend.aitona.documents

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.RefreshSignal
import org.barend.aitona.foundation.UrlRequests
import org.barend.aitona.foundation.onRequest

data class DocumentsUiState(
    val index: DocumentsIndex = DocumentsIndex(),
    /** The folders the user went into, by name: empty at the top */
    val path: List<String> = emptyList(),
    val isLoading: Boolean = false,
    /** Loaded at least once, so an empty folder means: no documents */
    val isLoaded: Boolean = false,
    /** The path of the document whose link is being fetched */
    val opening: String? = null,
) {
    /** The folders on the way, with their titles, for the way back */
    val trail: List<DocumentFolder> = path.indices.mapNotNull { index.folderAt(path.subList(0, it + 1)) }

    val folders: List<DocumentFolder> get() = if (path.isEmpty()) index.folders else trail.lastOrNull()?.folders.orEmpty()

    val documents: List<DocumentEntry> get() = if (path.isEmpty()) index.documents else trail.lastOrNull()?.documents.orEmpty()
}

sealed interface DocumentsAction {
    /** Into a folder of the current one */
    data class OpenFolder(val folder: String) : DocumentsAction

    /** Back to the first [depth] folders of the path: 0 is the top */
    data class Back(val depth: Int) : DocumentsAction

    /** A document of the current folder, by its file name */
    data class Open(val file: String) : DocumentsAction

    /** The app's language ("nl"): the titles in that language, loaded anew when it changed */
    data class Language(val language: String) : DocumentsAction
}

class DocumentsViewModel(
    private val gateway: DocumentsGateway,
    private val messages: MessageStore,
    /** The app's language ("nl"), for the titles; DocumentsAction.Language changes it */
    private var language: String = "",
    /** The Reload of the settings */
    refresh: RefreshSignal? = null,
) : ViewModel() {
    private val state = MutableStateFlow(DocumentsUiState())
    val documentsUiState: StateFlow<DocumentsUiState> = state

    /** The documents to open outside the app (the screen opens them) */
    val urlRequests = UrlRequests()

    private var loadJob: Job? = null

    init {
        load()
        refresh.onRequest(viewModelScope) { load() }
    }

    fun onAction(action: DocumentsAction) {
        when (action) {
            is DocumentsAction.OpenFolder -> state.update { current ->
                if (current.folders.any { it.folder == action.folder }) current.copy(path = current.path + action.folder) else current
            }
            is DocumentsAction.Back -> state.update { it.copy(path = it.path.take(action.depth.coerceAtLeast(0))) }
            is DocumentsAction.Open -> open(documentPath(state.value.path, DocumentEntry(action.file, "")))
            is DocumentsAction.Language -> if (action.language != language) {
                language = action.language
                load()
            }
        }
    }

    private fun load() {
        loadJob?.cancel()   // a newer request (a Reload, another language) overtakes an older one
        state.update { it.copy(isLoading = true) }
        loadJob = viewModelScope.launch {
            gateway.documents(language).fold(
                onSuccess = { index ->
                    state.update { current ->
                        // As far into the folders as they still exist
                        val kept = current.path.indices.takeWhile { index.folderAt(current.path.subList(0, it + 1)) != null }.size
                        current.copy(index = index, path = current.path.take(kept), isLoaded = true)
                    }
                },
                onFailure = { error -> messages.show(error) },
            )
            state.update { it.copy(isLoading = false) }
        }
    }

    private fun open(path: String) {
        if (state.value.opening != null) return
        state.update { it.copy(opening = path) }
        viewModelScope.launch {
            gateway.link(path).fold(
                onSuccess = { url -> urlRequests.open(url) },
                onFailure = { error -> messages.show(error) },
            )
            state.update { it.copy(opening = null) }
        }
    }
}
