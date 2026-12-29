package com.nuvio.app.features.player

import android.app.Application
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Another engine finds an audio track by language and label, so a pick made while the video loads needs both. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class ListedAudioTracksTest : ExoPlayerSurfaceTestBase() {
    @Test
    fun aPickWhileTheVideoReloadsKeepsItsLanguageAndLabel() {
        openPlayer(audio("1", "First", "en"), audio("2", "Second", "ja"))
        compose.runOnIdle { players.single().failDecoder() }

        compose.runOnIdle {
            controller.selectAudioTrack(1)
            assertChosen("ja", "Second")
        }
    }

    @Test
    fun aPickIsFoundAgainWithOtherIdsInAnotherOrder() {
        PlayerSettingsRepository.setLibassRenderMode("OVERLAY")
        openPlayer(audio("1", "First", "en"), audio("2", "Second", "ja"))
        val player = players.single()
        // Attaching a subtitle reloads the video and renames its tracks.
        compose.runOnIdle { controller.setSubtitleUri("https://example.test/subtitle.ass") }

        compose.runOnIdle {
            controller.selectAudioTrack(1)
            assertChosen("ja", "Second")
            player.embeddedTracks = player.embeddedTracks.reversed()
            player.reportTracks()
            player.reportTracks()
            assertEquals("0:2", player.selected(C.TRACK_TYPE_AUDIO)?.id)
            assertChosen("ja", "Second")
        }
    }

    @Test
    fun aPickAmongTracksWithOneIdKeepsItsLanguageAndLabel() {
        openPlayer(audio("0", "English", "en"), audio("0", "Japanese", "ja"))
        compose.runOnIdle { players.single().failDecoder() }

        compose.runOnIdle {
            controller.selectAudioTrack(1)
            assertChosen("ja", "Japanese")
        }
    }

    @Test
    fun aPickInAnotherSourceDoesNotUseTheOldTracks() {
        var source by mutableStateOf("https://example.test/first.mkv")
        compose.setContent {
            PlatformPlayerSurface(
                sourceUrl = source,
                playbackEngine = AndroidPlaybackEngine.ExoPlayer,
                onControllerReady = { controller = it },
                onSnapshot = {},
                onError = {},
            )
        }
        compose.runOnIdle {
            players.single().embeddedTracks = listOf(audio("1", "First", "en"), audio("2", "Second", "ja"))
            players.single().reportTracks()
            source = "https://example.test/second.mkv"
        }

        compose.runOnIdle {
            assertEquals(2, players.size)
            val player = players.last()
            controller.selectAudioTrack(1)
            assertNull(assertNotNull(controller.getChosenAudioTrack()).language)
            player.embeddedTracks = listOf(audio("2", "Third", "fr"), audio("3", "Fourth", "de"))
            player.reportTracks()
            player.reportTracks()
            assertEquals("Fourth", player.selected(C.TRACK_TYPE_AUDIO)?.label)
        }
    }

    private fun assertChosen(language: String, label: String) {
        val chosen = assertNotNull(controller.getChosenAudioTrack())
        assertEquals(language, chosen.language)
        assertTrue(label in chosen.label, chosen.label)
    }
}
