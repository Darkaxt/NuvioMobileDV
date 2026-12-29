package com.nuvio.app.features.downloads

import android.app.Application
import com.nuvio.app.core.storage.LocalAccountDataCleaner
import com.nuvio.app.core.storage.PlatformLocalAccountDataCleaner
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.CyclicBarrier
import kotlin.concurrent.thread
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertTrue
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

/** Transfers that report whenever the test wants, also after they were stopped. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class DownloadsSignOutTest {
    private class Transfer(
        val item: DownloadItem,
        val onProgress: (Long, Long?) -> Unit,
        val onSuccess: (String, Long?) -> Unit,
        val onFailure: (String) -> Unit,
        val onPaused: () -> Unit,
    ) {
        @Volatile
        var cancelled = false

        fun reportEverything() {
            onProgress(7, 10)
            onFailure("lost")
            onSuccess("file:///made-up", 10)
            onPaused()
        }
    }

    private val transfers = CopyOnWriteArrayList<Transfer>()
    private val realStarter = DownloadsRepository.starter

    @BeforeTest
    fun setUp() {
        PlatformLocalAccountDataCleaner.initialize(RuntimeEnvironment.getApplication())
        DownloadsStorage.initialize(RuntimeEnvironment.getApplication())
        DownloadsRepository.starter = DownloadStarter { request, onProgress, onSuccess, onFailure, onPaused ->
            val transfer = Transfer(request.item, onProgress, onSuccess, onFailure, onPaused).also(transfers::add)
            object : DownloadsTaskHandle {
                override fun cancel() {
                    transfer.cancelled = true
                    // It may say so before cancel returns.
                    transfer.onPaused()
                }
            }
        }
    }

    @AfterTest
    fun tearDown() {
        DownloadsStorage.savePayload("")
        DownloadsRepository.onProfileChanged()
        DownloadsRepository.starter = realStarter
    }

    @Test
    fun theListAndRunningTransfersStayAtASignOut() {
        start("a")
        LocalAccountDataCleaner.wipe()
        assertFalse(transfers.single().cancelled)
        transfers.single().onProgress(7, 10)
        assertEquals(7, DownloadsRepository.uiState.value.items.single().downloadedBytes)
        assertNotNull(DownloadsStorage.loadPayload())
        transfers.single().onSuccess("file:///made-up", 10)
        assertEquals(DownloadStatus.Completed, DownloadsRepository.uiState.value.items.single().status)
    }

    @Test
    fun aStoppedTransferHasNoSayAboutTheNextOne() {
        start("a")
        DownloadsRepository.pauseDownload("a")
        assertTrue(transfers.single().cancelled)
        DownloadsRepository.resumeDownload("a")
        assertEquals(2, transfers.size)

        transfers.first().reportEverything()
        assertEquals(2, transfers.size, "the old transfer was started again")
        val item = DownloadsRepository.uiState.value.items.single()
        assertEquals(DownloadStatus.Downloading, item.status)
        assertEquals(0, item.downloadedBytes)

        transfers.last().onProgress(5, 10)
        assertEquals(5, DownloadsRepository.uiState.value.items.single().downloadedBytes)
        transfers.last().onSuccess("file:///made-up", 10)
        assertEquals(DownloadStatus.Completed, DownloadsRepository.uiState.value.items.single().status)
    }

    @Test
    fun aDownloadRemovedWhileItIsResumedIsNotStarted() {
        start("a")
        DownloadsRepository.pauseDownload("a")
        val lock = DownloadsRepository.javaClass.getDeclaredField("lock").apply { isAccessible = true }.get(DownloadsRepository)
        val resume = thread(start = false) { DownloadsRepository.resumeDownload("a") }
        synchronized(lock) {
            resume.start()
            // It has found the item and waits to put it back on the list.
            while (resume.state != Thread.State.BLOCKED) Thread.sleep(5)
            DownloadsRepository.cancelDownload("a")
        }
        resume.join()
        assertEquals(1, transfers.size, "started again")
        assertEquals(emptyList(), DownloadsRepository.uiState.value.items)
    }

    @Test
    fun aLostTransferFails() {
        start("a")
        transfers.single().onFailure("lost")
        val item = DownloadsRepository.uiState.value.items.single()
        assertEquals(DownloadStatus.Failed, item.status)
        assertEquals("lost", item.errorMessage)
    }

    @Test
    fun transfersThatReportTogetherDoNotLoseEachOther() {
        repeat(40) { round ->
            transfers.clear()
            val ids = List(8) { "r$round-$it" }
            start(*ids.toTypedArray())
            val together = CyclicBarrier(ids.size)
            transfers.toList().map { transfer ->
                thread {
                    together.await()
                    transfer.onProgress(5, 10)
                    transfer.onSuccess("file:///made-up", 10)
                }
            }.forEach(Thread::join)
            val done = DownloadsRepository.uiState.value.items.count { it.status == DownloadStatus.Completed }
            assertEquals(ids.size, done, "round $round")
            val shown = DownloadsRepository.uiState.value.items
            DownloadsRepository.onProfileChanged()
            assertEquals(shown, DownloadsRepository.uiState.value.items, "what was saved in round $round")
        }
    }

    private fun start(vararg ids: String) {
        DownloadsStorage.savePayload(
            ids.joinToString(",", """{"items":[""", "]}") { id ->
                """{"id":"$id","contentType":"movie","parentMetaId":"tt$id","parentMetaType":"movie","videoId":"tt$id",
                "title":"T","streamTitle":"S","providerName":"P","sourceUrl":"https://one.example/a.mkv",
                "fileName":"$id.mkv","status":"Paused","createdAtEpochMs":1,"updatedAtEpochMs":1}"""
            },
        )
        DownloadsRepository.onProfileChanged()
        ids.forEach(DownloadsRepository::resumeDownload)
        assertEquals(ids.size, transfers.size)
    }
}
