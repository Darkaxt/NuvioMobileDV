package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.TestProfileStores
import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.data.mdblist.MdbListScoresRepository
import com.nuvio.tv.data.mdblist.MdbListServerSource
import com.nuvio.tv.data.mdblist.MdbListTestScoresServer
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class MdbListServerSettingsViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    private val profiles = TestProfileStores()
    private val store = MDBListSettingsDataStore(profiles.factory, profiles.profileManager)
    private val server = MdbListTestScoresServer()
    private val source = MdbListServerSource(server) { 1_800_000_000_000L }
    private val scores = mockk<MdbListScoresRepository> { every { this@mockk.server } returns source }

    private val address = "https://scores.example"

    private fun TestScope.viewModel() = MdbListServerSettingsViewModel(store, scores, mockk()).also { runCurrent() }

    @Test
    fun `a saved pair is checked at once and its key is not shown`() = runTest {
        val viewModel = viewModel()
        assertEquals(ScoresServerUiState(), viewModel.uiState.value)
        val answer = CompletableDeferred<Unit>()
        server.beforeAnswer = { answer.await() }
        assertTrue(viewModel.save(" $address/ ", " made-up "))
        runCurrent()
        assertEquals(ScoresServerUiState(address, hasKey = true, ScoresServerStatus.CHECKING), viewModel.uiState.value)
        answer.complete(Unit)
        runCurrent()
        assertEquals(ScoresServerStatus.CONNECTED, viewModel.uiState.value.status)
        assertEquals(listOf("made-up"), server.questions.map { it.key })
        assertFalse("made-up" in viewModel.uiState.value.toString())
    }

    @Test
    fun `an empty key keeps the stored one only for the same address`() = runTest {
        val viewModel = viewModel()
        viewModel.save(address, "made-up")
        runCurrent()
        viewModel.save(address, "")
        runCurrent()
        assertEquals("made-up", store.serverForm.first().key)
        viewModel.save("https://other.example", "")
        runCurrent()
        assertEquals("", store.serverForm.first().key)
        assertEquals(ScoresServerStatus.KEY_MISSING, viewModel.uiState.value.status)
        assertTrue(server.questions.none { "other.example" in it.url })
    }

    @Test
    fun `an address that cannot be used changes nothing, and an empty one removes both`() = runTest {
        val viewModel = viewModel()
        viewModel.save(address, "made-up")
        runCurrent()
        assertFalse(viewModel.save("http://scores.example", "other"))
        runCurrent()
        assertEquals(address to "made-up", store.serverForm.first().let { it.address to it.key })
        assertTrue(viewModel.save("", ""))
        runCurrent()
        assertEquals(ScoresServerUiState(), viewModel.uiState.value)
    }

    @Test
    fun `the check says what is wrong`() = runTest {
        val viewModel = viewModel()
        viewModel.save(address, "made-up")
        runCurrent()
        fun check(prepare: () -> Unit): ScoresServerStatus? {
            prepare()
            viewModel.check()
            runCurrent()
            return viewModel.uiState.value.status
        }
        assertEquals(ScoresServerStatus.WRONG_KEY, check { server.status = 401 })
        assertEquals(ScoresServerStatus.NO_MDBLIST_KEY, check { server.status = 200; server.upstream = "key_refused" })
        assertEquals(ScoresServerStatus.NOT_REACHABLE, check { server.status = 500 })
        assertEquals(ScoresServerStatus.CONNECTED, check { server.status = 200; server.upstream = "ok" })
    }

    @Test
    fun `address key and result belong to one profile`() = runTest {
        val viewModel = viewModel()
        viewModel.save(address, "made-up")
        runCurrent()
        profiles.active.value = 2
        runCurrent()
        assertEquals(ScoresServerUiState(), viewModel.uiState.value)
        assertEquals("", store.settings.first().server?.address.orEmpty())
        // Also with the same pair: the result of the other profile's check is not this one's.
        store.setServer(address, "made-up", 2)
        runCurrent()
        assertEquals(ScoresServerUiState(address, hasKey = true, status = null), viewModel.uiState.value)
        profiles.active.value = 1
        runCurrent()
        assertEquals(address, viewModel.uiState.value.address)
    }
}
