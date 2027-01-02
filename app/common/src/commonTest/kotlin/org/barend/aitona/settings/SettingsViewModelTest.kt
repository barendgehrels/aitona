package org.barend.aitona.settings

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.uiText
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.message_exported_to
import org.barend.aitona.tree.ExportedFile
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

@OptIn(ExperimentalCoroutinesApi::class)
class SettingsViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val file = ExportedFile("aitona-2026-12-06.ged", "0 HEAD\n0 TRLR\n")

    @Test
    fun exportSavesTheFile() = runTest(dispatcher) {
        val saved = mutableListOf<Pair<String, String>>()
        val messages = MessageStore()
        val viewModel = SettingsViewModel(
            exportGedcom = { Result.success(file) }, messages,
            saveFile = { name, text -> saved += name to text; "/tmp/$name" },
        )
        viewModel.onAction(SettingsAction.ExportGedcom(person = null))
        assertTrue(viewModel.settingsUiState.value.isExporting)
        advanceUntilIdle()
        assertEquals(listOf(file.name to file.text), saved)
        assertFalse(viewModel.settingsUiState.value.isExporting)
        assertEquals(uiText(Res.string.message_exported_to, "/tmp/aitona-2026-12-06.ged"), messages.messages.value.single().text)
    }

    @Test
    fun aCancelledSaveSaysNothing() = runTest(dispatcher) {
        val messages = MessageStore()
        val viewModel = SettingsViewModel(exportGedcom = { Result.success(file) }, messages, saveFile = { _, _ -> null })
        viewModel.onAction(SettingsAction.ExportGedcom(person = null))
        advanceUntilIdle()
        assertTrue(messages.messages.value.isEmpty())
        assertFalse(viewModel.settingsUiState.value.isExporting)
    }

    @Test
    fun aFailedExportIsAnError() = runTest(dispatcher) {
        val messages = MessageStore()
        val viewModel = SettingsViewModel(
            exportGedcom = { Result.failure(IllegalStateException("offline")) }, messages,
            saveFile = { _, _ -> error("not saved") },
        )
        viewModel.onAction(SettingsAction.ExportGedcom(person = null))
        advanceUntilIdle()
        assertTrue(messages.messages.value.single().isError)
        assertFalse(viewModel.settingsUiState.value.isExporting)
    }

    @Test
    fun theDialogOpensAndClosesItsOwn() = runTest(dispatcher) {
        val viewModel = SettingsViewModel(exportGedcom = { Result.success(file) }, MessageStore(), saveFile = { _, _ -> null })
        assertFalse(viewModel.settingsUiState.value.isExportOpen)
        viewModel.onAction(SettingsAction.OpenExport)
        assertTrue(viewModel.settingsUiState.value.isExportOpen)
        viewModel.onAction(SettingsAction.CloseExport)
        assertFalse(viewModel.settingsUiState.value.isExportOpen)
    }

    @Test
    fun theDialogStaysOpenDuringAnExportAndClosesAfterIt() = runTest(dispatcher) {
        val viewModel = SettingsViewModel(exportGedcom = { Result.success(file) }, MessageStore(), saveFile = { _, _ -> "/tmp/x" })
        viewModel.onAction(SettingsAction.OpenExport)
        viewModel.onAction(SettingsAction.ExportGedcom(person = null))
        viewModel.onAction(SettingsAction.CloseExport)   // ignored while exporting
        assertTrue(viewModel.settingsUiState.value.isExportOpen)
        advanceUntilIdle()
        assertFalse(viewModel.settingsUiState.value.isExportOpen)
    }
}
