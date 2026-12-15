package org.barend.aitona.info

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.barend.aitona.foundation.MessageStore
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

private class FakeInfoGateway(var result: Result<String>) : InfoGateway {
    val languages = mutableListOf<String>()
    override suspend fun treeInfo(language: String): Result<String> {
        languages += language
        return result
    }
}

@OptIn(ExperimentalCoroutinesApi::class)
class InfoViewModelTest {
    private val dispatcher = StandardTestDispatcher()

    @BeforeTest
    fun setUp() = Dispatchers.setMain(dispatcher)

    @AfterTest
    fun tearDown() = Dispatchers.resetMain()

    @Test
    fun theTextIsParsedOnce() = runTest(dispatcher) {
        val viewModel = InfoViewModel(FakeInfoGateway(Result.success("# Title\n\nText")), MessageStore(), language = "nl")
        advanceUntilIdle()
        val state = viewModel.infoUiState.value
        assertTrue(state.isLoaded)
        assertEquals(listOf(InfoBlock.Title("Title"), InfoBlock.Paragraph("Text")), state.blocks)
    }

    @Test
    fun anEmptyTextIsLoadedToo() = runTest(dispatcher) {
        val viewModel = InfoViewModel(FakeInfoGateway(Result.success("")), MessageStore())
        advanceUntilIdle()
        assertTrue(viewModel.infoUiState.value.isLoaded)
        assertTrue(viewModel.infoUiState.value.blocks.isEmpty())
    }

    @Test
    fun aNewLanguageLoadsAgainOnlyWhenItChanged() = runTest(dispatcher) {
        val gateway = FakeInfoGateway(Result.success("Text"))
        val viewModel = InfoViewModel(gateway, MessageStore(), language = "en")
        advanceUntilIdle()
        viewModel.onLanguage("en")
        advanceUntilIdle()
        viewModel.onLanguage("nl")
        advanceUntilIdle()
        assertEquals(listOf("en", "nl"), gateway.languages)
    }

    @Test
    fun aFailureKeepsThePageEmptyAndNotLoaded() = runTest(dispatcher) {
        val viewModel = InfoViewModel(FakeInfoGateway(Result.failure(IllegalStateException("offline"))), MessageStore())
        advanceUntilIdle()
        assertTrue(!viewModel.infoUiState.value.isLoaded)
        assertTrue(!viewModel.infoUiState.value.isLoading)
    }
}
