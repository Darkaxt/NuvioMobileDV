package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.TestProfileStores
import com.nuvio.tv.core.qr.QrCodeGenerator
import com.nuvio.tv.core.server.DeviceIpAddress
import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.data.mdblist.MdbListScoresRepository
import com.nuvio.tv.data.mdblist.MdbListServer
import com.nuvio.tv.data.mdblist.MdbListServerSource
import com.nuvio.tv.data.mdblist.MdbListTestScoresServer
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkObject
import io.mockk.unmockkAll
import java.net.Socket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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

    private fun TestScope.viewModel() = MdbListServerSettingsViewModel(store, scores, mockk()).also {
        it.onPaneShown()
        runCurrent()
    }

    @After
    fun tearDown() = unmockkAll()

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

    @Test
    fun `a check that is no longer wanted learns nothing about the server`() = runTest {
        val viewModel = viewModel()
        val pair = requireNotNull(MdbListServer.of(address, "made-up"))
        for (leave in listOf<() -> Unit>({ viewModel.save("", "") }, viewModel::onPaneHidden)) {
            viewModel.onPaneShown()
            server.beforeAnswer = {}
            server.status = 200
            viewModel.save(address, "made-up")
            runCurrent()
            val answer = CompletableDeferred<Unit>()
            server.beforeAnswer = { answer.await() }
            server.status = 401
            viewModel.check()
            runCurrent()
            assertEquals(ScoresServerStatus.CHECKING, viewModel.uiState.value.status)
            leave()
            runCurrent()
            answer.complete(Unit)
            runCurrent()
            assertFalse(pair in source.refused.first())
            assertNull(viewModel.uiState.value.status)
        }
        // Nor does one begin while the pane is not there.
        val before = server.questions.size
        viewModel.check()
        runCurrent()
        assertEquals(before, server.questions.size)
    }

    @Test
    fun `the page for the phone ends with the pane, also while it is started`() = runTest {
        val urls = LinkedBlockingQueue<String>()
        val gate = CountDownLatch(1)
        mockkObject(DeviceIpAddress, QrCodeGenerator)
        every { DeviceIpAddress.get(any()) } returns "127.0.0.1"
        every { QrCodeGenerator.generate(any(), any(), any()) } answers {
            urls += firstArg<String>()
            gate.await(20, TimeUnit.SECONDS)
            mockk()
        }
        val viewModel = viewModel()
        viewModel.startPhonePage()
        runCurrent()
        val starting = requireNotNull(urls.poll(20, TimeUnit.SECONDS))
        assertTrue(isOpen(starting))
        viewModel.onPaneHidden()
        gate.countDown()
        repeat(20) { runCurrent(); Thread.sleep(5) }
        assertFalse(viewModel.phoneState.value.isActive)
        assertFalse(isOpen(starting))

        viewModel.onPaneShown()
        viewModel.startPhonePage()
        repeat(400) { if (!viewModel.phoneState.value.isActive) { runCurrent(); Thread.sleep(5) } }
        val shown = requireNotNull(viewModel.phoneState.value.serverUrl)
        assertTrue(isOpen(shown))
        viewModel.onPaneHidden()
        assertFalse(viewModel.phoneState.value.isActive)
        assertFalse(isOpen(shown))
    }

    private fun isOpen(url: String) = runCatching { Socket("127.0.0.1", url.substringAfterLast(':').toInt()).close() }.isSuccess
}
