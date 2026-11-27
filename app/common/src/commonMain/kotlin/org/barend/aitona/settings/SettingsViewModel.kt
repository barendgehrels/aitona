package org.barend.aitona.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.saveTextFile
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.message_exported_to
import org.barend.aitona.resources.message_not_saved
import org.barend.aitona.tree.ExportedFile

data class SettingsUiState(val isExporting: Boolean = false)

sealed interface SettingsAction {
    data object ExportGedcom : SettingsAction
}

class SettingsViewModel(
    /** The whole tree as a GEDCOM file, from the service */
    private val exportGedcom: suspend () -> Result<ExportedFile>,
    private val messages: MessageStore,
    /** Saves a file (name, text); where it went, or null when cancelled */
    private val saveFile: suspend (String, String) -> String? = ::saveTextFile,
) : ViewModel() {
    private val state = MutableStateFlow(SettingsUiState())
    val settingsUiState: StateFlow<SettingsUiState> = state

    fun onAction(action: SettingsAction) {
        when (action) {
            SettingsAction.ExportGedcom -> export()
        }
    }

    private fun export() {
        if (state.value.isExporting) return
        state.update { it.copy(isExporting = true) }
        viewModelScope.launch {
            exportGedcom().fold(
                onSuccess = { file ->
                    runCatching { saveFile(file.name, file.text) }.fold(
                        onSuccess = { where -> if (where != null) messages.show(Res.string.message_exported_to, where) },
                        onFailure = { error -> messages.show(Res.string.message_not_saved, error.message.orEmpty(), isError = true) },
                    )
                },
                onFailure = { error -> messages.show(error) },
            )
            state.update { it.copy(isExporting = false) }
        }
    }
}
