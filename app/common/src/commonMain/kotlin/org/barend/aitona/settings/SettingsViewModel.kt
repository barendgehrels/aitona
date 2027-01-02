package org.barend.aitona.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.saveTextFile
import org.barend.aitona.gedcom.ExportRequest
import org.barend.aitona.gedcom.ExportScope
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.message_exported_to
import org.barend.aitona.resources.message_not_saved
import org.barend.aitona.tree.ExportedFile

/** The export choices: the scope, and the switches (media off, notes and sources on by default) */
data class SettingsUiState(
    val isExporting: Boolean = false,
    val scope: ExportScope = ExportScope.EVERYONE,
    val media: Boolean = false,
    val notes: Boolean = true,
    val sources: Boolean = true,
    /** The export dialog is open */
    val isExportOpen: Boolean = false,
)

sealed interface SettingsAction {
    data object OpenExport : SettingsAction
    data object CloseExport : SettingsAction
    data class SetScope(val scope: ExportScope) : SettingsAction
    data class SetMedia(val on: Boolean) : SettingsAction
    data class SetNotes(val on: Boolean) : SettingsAction
    data class SetSources(val on: Boolean) : SettingsAction

    /** Export with the choices; [person] is the one selected in the tree, needed for a branch */
    data class ExportGedcom(val person: Int?) : SettingsAction
}

class SettingsViewModel(
    /** The tree as a GEDCOM file, from the service, for the query of the choices */
    private val exportGedcom: suspend (ExportRequest) -> Result<ExportedFile>,
    private val messages: MessageStore,
    /** Saves a file (name, text); where it went, or null when cancelled */
    private val saveFile: suspend (String, String) -> String? = ::saveTextFile,
) : ViewModel() {
    private val state = MutableStateFlow(SettingsUiState())
    val settingsUiState: StateFlow<SettingsUiState> = state

    fun onAction(action: SettingsAction) {
        when (action) {
            SettingsAction.OpenExport -> state.update { it.copy(isExportOpen = true) }
            SettingsAction.CloseExport -> state.update { if (it.isExporting) it else it.copy(isExportOpen = false) }
            is SettingsAction.SetScope -> state.update { it.copy(scope = action.scope) }
            is SettingsAction.SetMedia -> state.update { it.copy(media = action.on) }
            is SettingsAction.SetNotes -> state.update { it.copy(notes = action.on) }
            is SettingsAction.SetSources -> state.update { it.copy(sources = action.on) }
            is SettingsAction.ExportGedcom -> export(action.person)
        }
    }

    private fun export(person: Int?) {
        val current = state.value
        if (current.isExporting) return
        // A branch needs a person: without one nothing is exported
        if (current.scope != ExportScope.EVERYONE && person == null) return
        val request = ExportRequest(current.scope, person, current.media, current.notes, current.sources)
        state.update { it.copy(isExporting = true) }
        viewModelScope.launch {
            exportGedcom(request).fold(
                onSuccess = { file ->
                    runCatching { saveFile(file.name, file.text) }.fold(
                        onSuccess = { where -> if (where != null) messages.show(Res.string.message_exported_to, where) },
                        onFailure = { error -> messages.show(Res.string.message_not_saved, error.message.orEmpty(), isError = true) },
                    )
                },
                onFailure = { error -> messages.show(error) },
            )
            // The dialog closes when the export is over: the message tells how it went
            state.update { it.copy(isExporting = false, isExportOpen = false) }
        }
    }
}
