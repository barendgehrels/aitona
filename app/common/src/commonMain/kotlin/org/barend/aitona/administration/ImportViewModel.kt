package org.barend.aitona.administration

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import org.barend.aitona.account.UploadTokenResponse
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.PickedFile
import org.barend.aitona.foundation.RefreshSignal
import org.barend.aitona.gedcom.MARK_TAG_MAX_LENGTH
import org.barend.aitona.gedcom.MAX_GEDCOM_BYTES
import org.barend.aitona.gedcom.isValidMarkTag
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.message_imported
import org.barend.aitona.resources.message_not_read
import org.barend.aitona.resources.problem_import_file_too_large
import org.barend.aitona.resources.problem_import_mark_invalid
import org.barend.aitona.resources.problem_import_no_file
import org.jetbrains.compose.resources.StringResource
import org.barend.aitona.foundation.pickFile as platformPickFile

/**
 * The import dialog: the file, whether it adds or replaces, and the mark of its records. Replacing
 * is only offered when the service allows it ([canReplace]); otherwise the file adds.
 */
data class ImportDraft(
    val fileName: String? = null,
    val size: Int = 0,
    val canReplace: Boolean = false,
    val isAddition: Boolean = !canReplace,
    val mark: String = "",
) {
    fun problem(): StringResource? = when {
        fileName == null -> Res.string.problem_import_no_file
        size > MAX_GEDCOM_BYTES -> Res.string.problem_import_file_too_large
        !isValidMarkTag(mark) -> Res.string.problem_import_mark_invalid
        else -> null
    }
}

/** A mark of a file name: "family" of "family 2026.ged" → "family_2026" */
fun markOfFileName(name: String): String =
    name.substringBeforeLast('.').map { if (it.isLetterOrDigit() || it == '-' || it == '_') it else '_' }
        .joinToString("").take(MARK_TAG_MAX_LENGTH).ifEmpty { "import" }

data class ImportUiState(
    val draft: ImportDraft? = null,
    val draftProblem: StringResource? = null,
    val isImporting: Boolean = false,
    /** Shown in a dialog, for the CLI */
    val uploadToken: UploadTokenResponse? = null,
    val isGettingToken: Boolean = false,
)

sealed interface ImportAction {
    data object Open : ImportAction
    data object PickFile : ImportAction
    data class SetAddition(val isAddition: Boolean) : ImportAction
    data class SetMark(val mark: String) : ImportAction
    data object Import : ImportAction
    data object Cancel : ImportAction
    data object GetUploadToken : ImportAction
    data object CloseUploadToken : ImportAction
}

class ImportViewModel(
    private val gateway: ImportGateway,
    private val messages: MessageStore,
    /** The tree and documents load anew after an import */
    private val refresh: RefreshSignal? = null,
    private val pickFile: suspend () -> PickedFile? = ::platformPickFile,
) : ViewModel() {
    private val state = MutableStateFlow(ImportUiState())
    val importUiState: StateFlow<ImportUiState> = state
    private var picked: PickedFile? = null

    fun onAction(action: ImportAction) {
        when (action) {
            ImportAction.Open -> open()
            ImportAction.PickFile -> pick()
            is ImportAction.SetAddition -> changeDraft { it.copy(isAddition = action.isAddition || !it.canReplace) }
            is ImportAction.SetMark -> changeDraft { it.copy(mark = action.mark.trim()) }
            ImportAction.Import -> import()
            ImportAction.Cancel -> {
                picked = null
                state.update { it.copy(draft = null, draftProblem = null) }
            }
            ImportAction.GetUploadToken -> getUploadToken()
            ImportAction.CloseUploadToken -> state.update { it.copy(uploadToken = null) }
        }
    }

    /** Asks the service first whether replacing is allowed; when that fails, only adding */
    private fun open() {
        picked = null
        viewModelScope.launch {
            val canReplace = gateway.importInfo().fold(
                onSuccess = { it.canReplace },
                onFailure = { messages.show(it); false },
            )
            state.update { it.copy(draft = ImportDraft(canReplace = canReplace), draftProblem = null) }
        }
    }

    private fun changeDraft(change: (ImportDraft) -> ImportDraft) =
        state.update { current -> current.copy(draft = current.draft?.let(change), draftProblem = null) }

    private fun pick() {
        viewModelScope.launch {
            val file = runCatching { pickFile() }.getOrElse { error ->
                messages.show(Res.string.message_not_read, error.message.orEmpty(), isError = true)
                null
            } ?: return@launch
            picked = file
            changeDraft { it.copy(fileName = file.name, size = file.bytes.size, mark = markOfFileName(file.name)) }
        }
    }

    private fun import() {
        val draft = state.value.draft ?: return
        if (state.value.isImporting) return
        val file = picked
        draft.problem()?.let { problem -> state.update { it.copy(draftProblem = problem) }; return }
        if (file == null) return
        state.update { it.copy(isImporting = true) }
        viewModelScope.launch {
            gateway.importGedcom(file.bytes, draft.isAddition, draft.mark).fold(
                onSuccess = { answer ->
                    picked = null
                    state.update { it.copy(draft = null) }
                    messages.show(Res.string.message_imported, answer.individuals, answer.families, answer.messageCount)
                    refresh?.request()
                },
                onFailure = { messages.show(it) },
            )
            state.update { it.copy(isImporting = false) }
        }
    }

    private fun getUploadToken() {
        if (state.value.isGettingToken) return
        state.update { it.copy(isGettingToken = true) }
        viewModelScope.launch {
            gateway.uploadToken().fold(
                onSuccess = { token -> state.update { it.copy(uploadToken = token) } },
                onFailure = { messages.show(it) },
            )
            state.update { it.copy(isGettingToken = false) }
        }
    }
}
