package com.nuvio.app.features.player

import android.app.Application
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import kotlin.test.Test
import kotlin.test.assertEquals

/** A reload can number the tracks differently, and a file can have several tracks with one label. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34], application = Application::class)
class SameTrackTest {
    private val stereo = track("0:1", channels = 2)
    private val surround = track("0:2", channels = 6)

    @Test
    fun theMixDecidesBetweenTracksWithOneLabel() {
        assertEquals(1, indexOfSameTrack(listOf(stereo, surround), track("2", channels = 6), 1))
        assertEquals(0, indexOfSameTrack(listOf(surround, stereo), track("2", channels = 6), 1))
    }

    @Test
    fun thePlaceDecidesBetweenEqualTracks() =
        assertEquals(1, indexOfSameTrack(listOf(stereo, stereo), track("2", channels = 2), 1))

    @Test
    fun theIdAndAUniqueLabelComeFirst() {
        assertEquals(1, indexOfSameTrack(listOf(stereo, surround), track("0:2", channels = 2), 0))
        assertEquals(1, indexOfSameTrack(listOf(stereo, track("0:3", 6, "Commentary")), track("3", 2, "Commentary"), 0))
    }

    private fun track(id: String, channels: Int, label: String = "English"): Format =
        Format.Builder().setId(id).setLabel(label).setLanguage("en")
            .setSampleMimeType(MimeTypes.AUDIO_AAC).setChannelCount(channels).build()
}
