package org.barend.aitona.administration

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.barend.aitona.account.UploadTokenResponse
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.PickedFile
import org.barend.aitona.foundation.RefreshSignal
import org.barend.aitona.gedcom.ImportInfoResponse
import org.barend.aitona.gedcom.ImportResponse
import org.barend.aitona.resources.Res
import org.barend.aitona.resources.problem_import_mark_invalid
import org.barend.aitona.resources.problem_import_no_file
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private class FakeImportGateway(private val canReplace: Boolean = true) : ImportGateway {
    val imports = mutableListOf<Triple<Int, Boolean, String>>()
    var tokens = 0

    override suspend fun importInfo(): Result<ImportInfoResponse> = Result.success(ImportInfoResponse(canReplace))

    override suspend fun importGedcom(bytes: ByteArray, isAddition: Boolean, mark: String): Result<ImportResponse> {
        imports += Triple(bytes.size, isAddition, mark)
        return Result.success(ImportResponse(3, 1, 4, 0, 0, 20, emptyList(), 0))
    }

    override suspend fun uploadToken(): Result<UploadTokenResponse> {
        tokens++
        return Result.success(UploadTokenResponse("upload_abc", "2026-12-12T18:00:00.000Z"))
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class ImportViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun marksOfFileNames() {
        assertEquals("family_2026", markOfFileName("family 2026.ged"))
        assertEquals("bach", markOfFileName("bach.ged"))
        assertEquals("import", markOfFileName(".ged"))
    }

    @Test
    fun importAddsWithTheMarkAndReloads() = runTest(dispatcher) {
        val gateway = FakeImportGateway()
        val refresh = RefreshSignal()
        val viewModel = ImportViewModel(gateway, MessageStore(), refresh, pickFile = { PickedFile("additions.ged", ByteArray(5)) })
        viewModel.onAction(ImportAction.Open)
        advanceUntilIdle()
        assertEquals(false, viewModel.importUiState.value.draft?.isAddition)
        viewModel.onAction(ImportAction.Import)
        assertEquals(Res.string.problem_import_no_file, viewModel.importUiState.value.draftProblem)
        viewModel.onAction(ImportAction.PickFile)
        advanceUntilIdle()
        assertEquals("additions", viewModel.importUiState.value.draft?.mark)
        viewModel.onAction(ImportAction.SetAddition(true))
        viewModel.onAction(ImportAction.SetMark("with space"))
        viewModel.onAction(ImportAction.Import)
        assertEquals(Res.string.problem_import_mark_invalid, viewModel.importUiState.value.draftProblem)
        viewModel.onAction(ImportAction.SetMark("additions_1"))
        viewModel.onAction(ImportAction.Import)
        advanceUntilIdle()
        assertEquals(Triple(5, true, "additions_1"), gateway.imports.single())
        assertNull(viewModel.importUiState.value.draft)
        assertEquals(1, refresh.requests.value)
    }

    @Test
    fun withoutReplacingOnlyAdditions() = runTest(dispatcher) {
        val gateway = FakeImportGateway(canReplace = false)
        val viewModel = ImportViewModel(gateway, MessageStore(), pickFile = { PickedFile("family.ged", ByteArray(5)) })
        viewModel.onAction(ImportAction.Open)
        advanceUntilIdle()
        assertEquals(true, viewModel.importUiState.value.draft?.isAddition)
        viewModel.onAction(ImportAction.SetAddition(false))
        assertEquals(true, viewModel.importUiState.value.draft?.isAddition)
        viewModel.onAction(ImportAction.PickFile)
        advanceUntilIdle()
        viewModel.onAction(ImportAction.Import)
        advanceUntilIdle()
        assertEquals(Triple(5, true, "family"), gateway.imports.single())
    }

    @Test
    fun uploadTokenIsShownUntilClosed() = runTest(dispatcher) {
        val viewModel = ImportViewModel(FakeImportGateway(), MessageStore())
        viewModel.onAction(ImportAction.GetUploadToken)
        advanceUntilIdle()
        assertEquals("upload_abc", viewModel.importUiState.value.uploadToken?.token)
        viewModel.onAction(ImportAction.CloseUploadToken)
        assertNull(viewModel.importUiState.value.uploadToken)
    }
}
