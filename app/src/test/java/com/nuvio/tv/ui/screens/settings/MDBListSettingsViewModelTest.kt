package com.nuvio.tv.ui.screens.settings

import com.nuvio.tv.MainDispatcherRule
import com.nuvio.tv.R
import com.nuvio.tv.data.local.MDBListSettingsDataStore
import com.nuvio.tv.data.mdblist.MdbListQuota
import com.nuvio.tv.data.mdblist.MdbListTestHarness
import com.nuvio.tv.data.mdblist.MdbListTestScoresStorage
import com.nuvio.tv.data.remote.api.MDBListApi
import com.nuvio.tv.domain.model.MDBListSettings
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.Headers
import okhttp3.Protocol
import okhttp3.Request
import okhttp3.ResponseBody.Companion.toResponseBody
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import retrofit2.Response

@OptIn(ExperimentalCoroutinesApi::class)
class MDBListSettingsViewModelTest {
    @get:Rule
    val mainDispatcher = MainDispatcherRule()

    @Test
    fun `connected account can save and clear a separate ratings key`() = runTest {
        val harness = MdbListTestHarness()
        val preferences = MutableStateFlow(MDBListSettings(enabled = true))
        val store = mockk<MDBListSettingsDataStore> {
            every { settings } returns preferences
            coEvery { setApiKey(any()) } coAnswers {
                preferences.value = preferences.value.copy(apiKey = firstArg())
            }
        }
        val api = mockk<MDBListApi> {
            coEvery { getUser("separate-key") } returns Response.success(Unit)
        }
        val viewModel = MDBListSettingsViewModel(store, api, harness.store, MdbListQuota(MdbListTestScoresStorage()))
        runCurrent()
        assertFalse(viewModel.uiState.value.isConnected)

        harness.connected()
        runCurrent()
        assertTrue(viewModel.uiState.value.isConnected)
        assertEquals("", viewModel.uiState.value.apiKey)

        var saves = 0
        viewModel.validateAndSaveApiKey(" separate-key ") { saves++ }
        settle(viewModel)
        assertEquals(1, saves)
        assertEquals("separate-key", viewModel.uiState.value.apiKey)
        assertTrue(viewModel.uiState.value.isConnected)
        coVerify(exactly = 1) { api.getUser("separate-key") }

        viewModel.validateAndSaveApiKey("") { saves++ }
        runCurrent()
        assertEquals(2, saves)
        assertEquals("", viewModel.uiState.value.apiKey)
        assertTrue(viewModel.uiState.value.isConnected)
        coVerify(exactly = 1) { api.getUser(any()) }

        harness.store.clearAuth()
        runCurrent()
        assertFalse(viewModel.uiState.value.isConnected)
    }

    @Test
    fun `checking a key counts for the day before a poster asks`() = runTest {
        val reset = "${System.currentTimeMillis() / 1_000 + 3_600}"
        fun limits(remaining: Int) = Headers.headersOf("x-ratelimit-limit", "1000", "x-ratelimit-remaining", "$remaining", "x-ratelimit-reset", reset)
        val saved = mutableListOf<String>()
        val store = mockk<MDBListSettingsDataStore> {
            every { settings } returns MutableStateFlow(MDBListSettings(enabled = true))
            coEvery { setApiKey(any()) } coAnswers { saved += firstArg<String>() }
        }
        val request = Request.Builder().url("https://api.example/").build()
        val api = mockk<MDBListApi> {
            coEvery { getUser("few") } returns Response.success(Unit, limits(1))
            coEvery { getUser("used-up") } returns Response.error(
                "".toResponseBody(),
                okhttp3.Response.Builder().request(request).protocol(Protocol.HTTP_1_1).code(429).message("").headers(limits(0)).build()
            )
            coEvery { getUser("wrong") } returns Response.error(403, "".toResponseBody())
        }
        val quota = MdbListQuota(MdbListTestScoresStorage())
        val viewModel = MDBListSettingsViewModel(store, api, MdbListTestHarness().store, quota)
        val errors = mutableListOf<Int>()
        backgroundScope.launch { viewModel.validationError.collect { errors += it } }
        runCurrent()
        assertTrue(quota.allowsPosters(listOf(MdbListQuota.keyAccount("few"))))
        for (key in listOf("few", "used-up", "used-up", "wrong")) {
            viewModel.validateAndSaveApiKey(key) {}
            settle(viewModel)
        }
        assertFalse(quota.allowsPosters(listOf(MdbListQuota.keyAccount("few"))))
        assertEquals(listOf("few"), saved)
        // The stop of the first answer is honoured: MDBList is not asked a second time.
        coVerify(exactly = 1) { api.getUser("used-up") }
        assertEquals(
            listOf(R.string.mdblist_key_check_not_now, R.string.mdblist_key_check_not_now, R.string.mdblist_invalid_api_key), errors
        )
    }

    /** The question runs on a thread of its own. */
    private fun TestScope.settle(viewModel: MDBListSettingsViewModel) {
        runCurrent()
        repeat(400) {
            if (!viewModel.validating.value) return@repeat
            Thread.sleep(5)
            runCurrent()
        }
        runCurrent()
        assertFalse(viewModel.validating.value)
    }
}
