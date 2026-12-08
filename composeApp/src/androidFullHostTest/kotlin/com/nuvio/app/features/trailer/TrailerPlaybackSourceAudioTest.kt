package com.nuvio.app.features.trailer

import kotlinx.coroutines.runBlocking
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

/**
 * Trailers must never be returned as a video-only source: YouTube's adaptive
 * video formats and HLS variant playlists carry no audio, so choosing one
 * without its audio plays the trailer silently.
 */
class TrailerPlaybackSourceAudioTest {

    private fun stream(url: String, height: Int) = StreamCandidate(
        client = "android",
        priority = 1,
        url = url,
        score = 1.0,
        hasN = false,
        height = height,
        fps = 30,
        ext = "mp4",
    )

    private val manifest = ManifestCandidate(
        client = "ios",
        priority = 2,
        manifestUrl = "https://example.com/hls_variant/index.m3u8",
        selectedVariantUrl = "https://example.com/hls_playlist/itag/137/index.m3u8",
        height = 1080,
        bandwidth = 4_000_000,
    )

    @Test
    fun `adaptive video is paired with its audio`() = runBlocking {
        val source = TrailerExtractionPlatform.buildPlaybackSource(
            bestManifest = manifest,
            bestProgressive = stream("https://example.com/progressive.mp4", 360),
            bestVideo = stream("https://example.com/video.mp4", 1080),
            bestAudio = stream("https://example.com/audio.m4a", 0),
        )
        assertEquals("https://example.com/video.mp4", source?.videoUrl)
        assertEquals("https://example.com/audio.m4a", source?.audioUrl)
    }

    @Test
    fun `missing adaptive audio falls back to the combined progressive file`() = runBlocking {
        val source = TrailerExtractionPlatform.buildPlaybackSource(
            bestManifest = manifest,
            bestProgressive = stream("https://example.com/progressive.mp4", 360),
            bestVideo = stream("https://example.com/video.mp4", 1080),
            bestAudio = null,
        )
        assertEquals("https://example.com/progressive.mp4", source?.videoUrl)
        assertNull(source?.audioUrl)
    }

    @Test
    fun `manifest fallback uses the master playlist, never the video-only variant`() = runBlocking {
        val source = TrailerExtractionPlatform.buildPlaybackSource(
            bestManifest = manifest,
            bestProgressive = null,
            bestVideo = stream("https://example.com/video.mp4", 1080),
            bestAudio = null,
        )
        assertEquals(manifest.manifestUrl, source?.videoUrl)
        assertNull(source?.audioUrl)
    }

    @Test
    fun `no source with audio yields null`() = runBlocking {
        val source = TrailerExtractionPlatform.buildPlaybackSource(
            bestManifest = null,
            bestProgressive = null,
            bestVideo = stream("https://example.com/video.mp4", 1080),
            bestAudio = null,
        )
        assertNull(source)
    }
}
