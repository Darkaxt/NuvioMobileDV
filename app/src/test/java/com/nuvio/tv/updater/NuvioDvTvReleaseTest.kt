package com.nuvio.tv.updater

import com.nuvio.tv.data.remote.dto.GitHubAssetDto
import com.nuvio.tv.data.remote.dto.GitHubReleaseDto
import org.junit.Assert.*
import org.junit.Test

class NuvioDvTvReleaseTest {
    @Test fun `TV stable channel excludes mobile and upstream releases`() {
        val releases = listOf(
            GitHubReleaseDto(tagName = "v1.9.0-nuviodv.99"),
            GitHubReleaseDto(tagName = "1.9.0"),
            GitHubReleaseDto(tagName = "tv-v1.1.1-nuviodv.2"),
            GitHubReleaseDto(tagName = "tv-v1.1.1-nuviodv.1"),
            GitHubReleaseDto(tagName = "tv-v1.1.2-beta.1", prerelease = true)
        )
        val result = ReleaseSelector.eligibleReleases(releases, UpdateChannel.STABLE, "tv-v")
        assertEquals(listOf("tv-v1.1.1-nuviodv.2", "tv-v1.1.1-nuviodv.1"), result.map { it.tagName })
        assertTrue(VersionUtils.isRemoteNewer(result.first().tagName, "1.1.1-nuviodv.1"))
        assertFalse(VersionUtils.isRemoteNewer(result.last().tagName, "1.1.1-nuviodv.1"))
    }

    @Test fun `ARMv7 TV never picks mobile or foreign ABI assets`() {
        fun asset(name: String) = GitHubAssetDto(name, "https://example.invalid/$name")
        val mobile = asset("NuvioDV-arm64-v8a.apk")
        val foreign = asset("NuvioDV-TV-1.1.1-arm64-v8a.apk")
        val compatible = asset("NuvioDV-TV-1.1.1-armeabi-v7a.apk")
        assertNull(AbiSelector.chooseBestApkAsset(listOf(mobile), listOf("armeabi-v7a")))
        assertNull(AbiSelector.chooseBestApkAsset(listOf(foreign), listOf("armeabi-v7a")))
        assertEquals(compatible, AbiSelector.chooseBestApkAsset(listOf(foreign, compatible), listOf("armeabi-v7a")))
    }
}
