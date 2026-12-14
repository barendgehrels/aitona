package org.barend.aitona.documents

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.barend.aitona.foundation.MessageStore
import org.barend.aitona.foundation.RefreshSignal
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

private class FakeDocumentsGateway(var result: Result<DocumentsIndex>) : DocumentsGateway {
    val linked = mutableListOf<String>()
    var loads = 0
    val languages = mutableListOf<String>()
    override suspend fun documents(language: String): Result<DocumentsIndex> {
        loads++
        languages += language
        return result
    }
    override suspend fun link(path: String): Result<String> {
        linked += path
        return Result.success("https://service/documents/$path?expires=1&signature=s")
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class DocumentsViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    private val newsletter = DocumentEntry("2026-11.pdf", "Newsletter November 2026", "2026-11-15")
    private val grave = DocumentEntry("eisenach.jpg", "Eisenach")
    private val about = DocumentEntry("about.pdf", "About")
    private val index = DocumentsIndex(
        folders = listOf(
            DocumentFolder("newsletters", "Newsletters", documents = listOf(newsletter)),
            DocumentFolder("graves", "Graves", folders = listOf(DocumentFolder("bach", "Bach", documents = listOf(grave)))),
        ),
        documents = listOf(about),
    )

    @Test
    fun theTopIsShownAtOnce() = runTest(dispatcher) {
        val gateway = FakeDocumentsGateway(Result.success(index))
        val viewModel = DocumentsViewModel(gateway, MessageStore(), language = "nl")
        assertTrue(viewModel.documentsUiState.value.isLoading)
        advanceUntilIdle()
        val state = viewModel.documentsUiState.value
        assertEquals(listOf("newsletters", "graves"), state.folders.map { it.folder })
        assertEquals(listOf(about), state.documents)
        assertTrue(state.isLoaded)
        assertFalse(state.isLoading)
        assertEquals(listOf("nl"), gateway.languages)
        // The same language again loads nothing; another one loads the titles in that one
        viewModel.onAction(DocumentsAction.Language("nl"))
        viewModel.onAction(DocumentsAction.Language("de"))
        advanceUntilIdle()
        assertEquals(listOf("nl", "de"), gateway.languages)
    }

    @Test
    fun intoFoldersAndBack() = runTest(dispatcher) {
        val viewModel = DocumentsViewModel(FakeDocumentsGateway(Result.success(index)), MessageStore())
        advanceUntilIdle()
        viewModel.onAction(DocumentsAction.OpenFolder("graves"))
        viewModel.onAction(DocumentsAction.OpenFolder("bach"))
        var state = viewModel.documentsUiState.value
        assertEquals(listOf("Graves", "Bach"), state.trail.map { it.title })
        assertEquals(listOf(grave), state.documents)
        viewModel.onAction(DocumentsAction.OpenFolder("nobody"))     // not there: stays
        assertEquals(listOf("graves", "bach"), viewModel.documentsUiState.value.path)
        viewModel.onAction(DocumentsAction.Back(1))
        state = viewModel.documentsUiState.value
        assertEquals(listOf("bach"), state.folders.map { it.folder })
        viewModel.onAction(DocumentsAction.Back(0))
        assertEquals(emptyList(), viewModel.documentsUiState.value.path)
    }

    @Test
    fun aDocumentInAFolderOpensByItsPath() = runTest(dispatcher) {
        val gateway = FakeDocumentsGateway(Result.success(index))
        val opened = mutableListOf<String>()
        val viewModel = DocumentsViewModel(gateway, MessageStore())
        backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { viewModel.urlRequests.urls.collect { opened += it } }
        advanceUntilIdle()
        viewModel.onAction(DocumentsAction.OpenFolder("graves"))
        viewModel.onAction(DocumentsAction.OpenFolder("bach"))
        viewModel.onAction(DocumentsAction.Open(grave.file))
        assertEquals("graves/bach/eisenach.jpg", viewModel.documentsUiState.value.opening)
        advanceUntilIdle()
        assertEquals(listOf("graves/bach/eisenach.jpg"), gateway.linked)
        assertEquals(listOf("https://service/documents/graves/bach/eisenach.jpg?expires=1&signature=s"), opened)
        assertNull(viewModel.documentsUiState.value.opening)
    }

    @Test
    fun aFailureIsAnErrorAndNotAnEmptyList() = runTest(dispatcher) {
        val messages = MessageStore()
        val viewModel = DocumentsViewModel(FakeDocumentsGateway(Result.failure(IllegalStateException("offline"))), messages)
        advanceUntilIdle()
        assertFalse(viewModel.documentsUiState.value.isLoaded)
        assertTrue(messages.messages.value.single().isError)
    }

    @Test
    fun theReloadOfTheSettingsLoadsAnewAndStaysInTheFolderIfItIsStillThere() = runTest(dispatcher) {
        val gateway = FakeDocumentsGateway(Result.success(index))
        val refresh = RefreshSignal()
        val viewModel = DocumentsViewModel(gateway, MessageStore(), refresh = refresh)
        advanceUntilIdle()
        viewModel.onAction(DocumentsAction.OpenFolder("graves"))
        viewModel.onAction(DocumentsAction.OpenFolder("bach"))
        // The folder bach is gone, graves stays
        gateway.result = Result.success(index.copy(folders = listOf(DocumentFolder("graves", "Graves"))))
        refresh.request()
        advanceUntilIdle()
        assertEquals(2, gateway.loads)
        assertEquals(listOf("graves"), viewModel.documentsUiState.value.path)
    }
}
