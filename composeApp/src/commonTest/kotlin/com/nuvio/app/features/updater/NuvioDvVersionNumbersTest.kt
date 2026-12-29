package com.nuvio.app.features.updater

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

// NuvioDV versions are `<upstream version>.<n>` since December 2026, and were `<upstream version>-nuviodv.<n>` before.
// Installed apps cannot read the new tag, so the release title keeps the old form until they are all updated.
class NuvioDvVersionNumbersTest {
    private val abis = listOf("arm64-v8a")

    private fun oldForm(version: String) =
        if ("nuviodv" in version) version else version.substringBeforeLast('.') + "-nuviodv." + version.substringAfterLast('.')

    private fun release(version: String, tag: String = "v$version", title: String = oldForm(version)) =
        """{"tag_name": "$tag", "name": "$title", "assets": [
            {"name": "NuvioDV-$version-arm64-v8a.apk", "browser_download_url": "https://example.com/$version"}]}"""

    // The TV app's releases are in the same list, and its version can be the higher one.
    private val tvReleases = listOf(
        release("tv", tag = "tv-v1.1.1.4", title = "NuvioDV TV 1.1.1.4"),
        release("tv", tag = "tv-v1.1.1-nuviodv.4", title = "NuvioDV TV 1.1.1-nuviodv.4 (for older installs)"),
    )

    private fun body(channel: UpdateChannel, releases: List<String>) =
        if (channel == UpdateChannel.STABLE) releases.first() else (tvReleases + releases).toString()

    private fun select(channel: UpdateChannel, releases: List<String>) =
        AppUpdaterRepository.selectUpdate(body(channel, releases), channel, abis)

    private fun isNewer(tag: String?, installed: String) =
        VersionUtils.isRemoteNewer(tag, installed)

    private fun selectAsReleased(channel: UpdateChannel, releases: List<String>) =
        ReleasedUpdater.AppUpdaterRepository.selectUpdate(body(channel, releases), channel, abis)

    private fun isNewerAsReleased(tag: String?, installed: String) =
        ReleasedUpdater.VersionUtils.isRemoteNewer(tag, installed)

    private val steps = listOf(
        "1.1.0-nuviodv.53" to "1.1.0.54",
        "1.1.0-nuviodv.9" to "1.1.0.10",
        "1.1.0.9" to "1.1.0.10",
        "1.1.0.99" to "1.1.0.100",
        "1.1.0.255" to "1.1.0.256",
        "1.1.0.999" to "1.1.0.1000",
        "1.1.0.54" to "1.1.1.1",
    )

    @Test
    fun everyChannelOffersTheNextVersion() = steps.forEach { (installed, next) ->
        UpdateChannel.entries.forEach { channel ->
            val update = select(channel, listOf(release(next), release(installed)))
            assertEquals("v$next", update?.tag, "$channel")
            assertEquals(next, update?.title, "$channel shows the version, not the old title")
            assertTrue(isNewer(update?.tag, installed), "$channel: $installed -> $next")
            assertFalse(isNewer(update?.tag, next), "$channel: $next offered to itself")
        }
    }

    @Test
    fun bothFormsAreOneVersionAndNeitherIsABeta() {
        listOf("1.1.0.54" to "1.1.0-nuviodv.54", "v1.1.0.54" to "1.1.0-nuviodv.54").forEach { (new, old) ->
            assertTrue(VersionUtils.isSameVersion(new, old))
            assertFalse(VersionUtils.isRemoteNewer(new, old))
            assertFalse(VersionUtils.isRemoteNewer(old, new))
            assertFalse(VersionUtils.isPrerelease(new))
            assertFalse(VersionUtils.isPrerelease(old))
        }
        assertFalse(VersionUtils.isSameVersion(null, null))
        assertFalse(VersionUtils.isSameVersion("1.1.0.54", "1.1.0.55"))
        assertTrue(VersionUtils.isSameVersion("preview", "preview"))
        assertFalse(VersionUtils.isSameVersion("preview", "nightly"))
    }

    @Test
    fun theFourthNumberCountsAboveThePlainVersionAndItsBetas() {
        listOf("1.1.0", "1.1.0-beta.70", "1.1.0-rc.1").forEach { lower ->
            assertTrue(VersionUtils.isRemoteNewer("1.1.0.1", lower), lower)
            assertFalse(VersionUtils.isRemoteNewer(lower, "1.1.0.1"), lower)
        }
        assertTrue(VersionUtils.isPrerelease("1.1.0-beta.1"))
        assertNull(VersionUtils.parse("1.1.0.1.2"))
    }

    @Test
    fun theReleasedAppFindsTheNewVersionThroughTheOldTitle() {
        val installed = "1.1.0-nuviodv.53"
        UpdateChannel.entries.forEach { channel ->
            val update = selectAsReleased(channel, listOf(release("1.1.0.54"), release(installed)))
            assertEquals("https://example.com/1.1.0.54", update?.assetUrl, "$channel")
            assertTrue(isNewerAsReleased(update?.tag, installed), "$channel")
        }
    }

    @Test
    fun theReleasedAppNeedsTheOldTitleExactly() {
        listOf("1.1.0.54", "NuvioDV 1.1.0-nuviodv.54").forEach { title ->
            assertNull(selectAsReleased(UpdateChannel.STABLE, listOf(release("1.1.0.54", title = title))), title)
        }
    }
}
