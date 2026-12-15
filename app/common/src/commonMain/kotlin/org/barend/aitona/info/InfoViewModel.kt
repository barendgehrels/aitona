package org.barend.aitona.info

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.RefreshSignal
import org.barend.aitona.foundation.onRequest

data class InfoUiState(
    /** The family's information, parsed; empty when there is none */
    val blocks: List<InfoBlock> = emptyList(),
    val isLoading: Boolean = false,
    /** Loaded at least once, so an empty page means: no information yet */
    val isLoaded: Boolean = false,
)

class InfoViewModel(
    private val gateway: InfoGateway,
    private val messages: MessageStore,
    /** The app's language ("nl"); a new one loads the file of that language */
    private var language: String = "",
    /** The Reload of the settings */
    refresh: RefreshSignal? = null,
) : ViewModel() {
    private val state = MutableStateFlow(InfoUiState())
    val infoUiState: StateFlow<InfoUiState> = state

    private var loadJob: Job? = null

    init {
        load()
        refresh.onRequest(viewModelScope) { load() }
    }

    /** The app's language: loaded anew when it changed */
    fun onLanguage(language: String) {
        if (language != this.language) {
            this.language = language
            load()
        }
    }

    private fun load() {
        loadJob?.cancel()   // a newer request (a Reload, another language) overtakes an older one
        state.update { it.copy(isLoading = true) }
        loadJob = viewModelScope.launch {
            gateway.treeInfo(language).fold(
                onSuccess = { markdown -> state.update { it.copy(blocks = parseTreeInfo(markdown), isLoaded = true) } },
                onFailure = { error -> messages.show(error) },
            )
            state.update { it.copy(isLoading = false) }
        }
    }
}
