package com.nuvio.app.features.autosync

import com.nuvio.app.features.player.AudioTrack
import com.nuvio.app.features.player.PlayerEngineController
import com.nuvio.app.features.player.SubtitleTrack
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest

/** mpv takes a synced copy while the viewer changes something. */
class AutoSyncMpvCoordinatorTest {
    private val named = mutableListOf<Pair<String, Int>>()

    @Test
    fun `a manual delay while mpv takes the copy names its subtitle and keeps the delay`() = runTest {
        whileMpvTakesTheCopy(accepted = true) { controller ->
            controller.cancelForManualSubtitleDelay()
            controller.setSubtitleDelayMs(250)
            controller.cancelForManualSubtitleDelay()
            controller.setSubtitleDelayMs(500)
        }

        assertEquals(listOf("new" to 500), named)
    }

    @Test
    fun `a newer choice after a manual delay is not overridden`() = runTest {
        whileMpvTakesTheCopy(accepted = true) { controller ->
            controller.cancelForManualSubtitleDelay()
            controller.setSubtitleDelayMs(250)
            controller.setSubtitleUri("chosen")
        }

        assertTrue(named.isEmpty())
    }

    @Test
    fun `a refused copy names nothing`() = runTest {
        whileMpvTakesTheCopy(accepted = false) { controller ->
            controller.cancelForManualSubtitleDelay()
            controller.setSubtitleDelayMs(250)
        }

        assertTrue(named.isEmpty())
    }

    @Test
    fun `a run that nothing ended goes on with the copy`() = runTest {
        val coordinator = coordinator()

        assertTrue(coordinator.handOver("new") { true })
        assertFalse(coordinator.handOver("new") { false })
        assertTrue(named.isEmpty())
    }

    private fun TestScope.whileMpvTakesTheCopy(accepted: Boolean, change: (AutoSyncMpvEngineController) -> Unit) {
        val coordinator = coordinator()
        val answer = CompletableDeferred<Boolean>()
        val run = launch { assertFalse(coordinator.handOver("new") { answer.await() }) }
        runCurrent()

        change(AutoSyncMpvEngineController(Player(), coordinator) { _, _ -> true })
        run.cancel()
        runCurrent()
        assertTrue(named.isEmpty())
        answer.complete(accepted)
        runCurrent()
        assertTrue(run.isCompleted)
    }

    private fun TestScope.coordinator() = AutoSyncMpvCoordinator(
        scope = this,
        sourceUrl = "https://video.test/a.mkv",
        sourceHeaders = emptyMap(),
        getSubtitleHeaders = { emptyMap() },
        getPreferredLanguage = { null },
        platform = object : AutoSyncMpvPlatform {
            override suspend fun writeSubtitleFile(fileName: String, content: String): String? = null
        },
    ).also { it.setAppliedListener { url, delayMs -> named += url to delayMs } }

    private class Player : PlayerEngineController {
        override fun play() = Unit
        override fun pause() = Unit
        override fun seekTo(positionMs: Long) = Unit
        override fun seekBy(offsetMs: Long) = Unit
        override fun retry() = Unit
        override fun setPlaybackSpeed(speed: Float) = Unit
        override fun getAudioTracks() = emptyList<AudioTrack>()
        override fun getSubtitleTracks() = emptyList<SubtitleTrack>()
        override fun applyAudioLanguagePreferences(languages: List<String>) = Unit
        override fun selectAudioTrack(index: Int) = Unit
        override fun selectSubtitleTrack(index: Int) = Unit
        override fun setSubtitleUri(url: String) = Unit
        override fun clearExternalSubtitle() = Unit
        override fun clearExternalSubtitleAndSelect(trackIndex: Int) = Unit
    }
}
