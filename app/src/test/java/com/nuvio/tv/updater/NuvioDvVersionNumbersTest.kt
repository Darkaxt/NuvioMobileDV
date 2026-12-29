package com.nuvio.tv.updater

import com.nuvio.tv.data.remote.dto.GitHubReleaseDto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

// NuvioDV TV versions are `<upstream version>.<n>` since December 2026, and were `<upstream version>-nuviodv.<n>` before.
// Installed boxes cannot read the new tag: the first such release is published again under the old form (the bridge).
class NuvioDvVersionNumbersTest {
    private fun release(version: String) = GitHubReleaseDto(tagName = "tv-v$version", name = "NuvioDV TV $version")

    // The phone app publishes in the same repository.
    private val phone = GitHubReleaseDto(tagName = "v1.9.0.54", name = "1.9.0-nuviodv.54")

    private fun newest(channel: UpdateChannel, vararg versions: String) =
        ReleaseSelector.eligibleReleases(listOf(phone) + versions.map(::release), channel, "tv-v").first().tagName

    @Test
    fun `every channel offers the next version`() {
        listOf(
            "1.1.1-nuviodv.3" to "1.1.1.4",
            "1.1.1-nuviodv.9" to "1.1.1.10",
            "1.1.1.9" to "1.1.1.10",
            "1.1.1.99" to "1.1.1.100",
            "1.1.1.255" to "1.1.1.256",
            "1.1.1.999" to "1.1.1.1000",
            "1.1.1.4" to "1.1.2.1",
        ).forEach { (installed, next) ->
            UpdateChannel.entries.forEach { channel ->
                val tag = newest(channel, installed, next)
                assertEquals("tv-v$next", tag)
                assertTrue("$installed -> $next", VersionUtils.isRemoteNewer(tag, installed))
                assertFalse("$next offered to itself", VersionUtils.isRemoteNewer(tag, next))
            }
        }
    }

    @Test
    fun `the bridge and the new release are one version and no beta`() {
        val new = "tv-v1.1.1.4"
        val bridge = "tv-v1.1.1-nuviodv.4"
        assertTrue(VersionUtils.isSameVersion(new, bridge))
        listOf(new, bridge).forEach { tag ->
            assertFalse(VersionUtils.isRemoteNewer(tag, "1.1.1.4"))
            assertFalse(VersionUtils.isPrerelease(tag))
        }
        assertFalse(VersionUtils.isSameVersion(null, new))
        assertFalse(VersionUtils.isSameVersion("tv-v1.1.1.5", new))
        // Dismissed under one tag stays dismissed under the other.
        assertFalse(UpdateBannerPolicy.shouldShow(true, false, true, dismissedTag = bridge, updateTag = new))
    }

    @Test
    fun `the fourth number counts above the plain version and its betas`() {
        listOf("1.1.1", "1.1.1-beta.70", "1.1.1-rc.1").forEach { lower ->
            assertTrue(VersionUtils.isRemoteNewer("tv-v1.1.1.1", lower))
            assertFalse(VersionUtils.isRemoteNewer(lower, "1.1.1.1"))
        }
        assertTrue(VersionUtils.isPrerelease("1.1.1-beta.1"))
    }

    @Test
    fun `an installed old version updates through the bridge only`() {
        val released = ReleasedUpdater.ReleaseSelector
        UpdateChannel.entries.forEach { channel ->
            val withoutBridge = listOf(phone, release("1.1.1.4"), release("1.1.1-nuviodv.3"))
            val stuck = released.eligibleReleases(withoutBridge, channel, "tv-v").first().tagName
            assertFalse(ReleasedUpdater.VersionUtils.isRemoteNewer(stuck, "1.1.1-nuviodv.3"))

            val offered = released.eligibleReleases(withoutBridge + release("1.1.1-nuviodv.4"), channel, "tv-v").first().tagName
            assertEquals("tv-v1.1.1-nuviodv.4", offered)
            assertTrue(ReleasedUpdater.VersionUtils.isRemoteNewer(offered, "1.1.1-nuviodv.3"))
        }
    }
}
