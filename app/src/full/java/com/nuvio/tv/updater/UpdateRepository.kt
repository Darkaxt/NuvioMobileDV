package com.nuvio.tv.updater

import com.nuvio.tv.BuildConfig
import com.nuvio.tv.data.remote.api.GitHubReleaseApi
import com.nuvio.tv.data.remote.dto.GitHubAssetDto
import com.nuvio.tv.data.remote.dto.GitHubReleaseDto
import com.nuvio.tv.updater.model.AppUpdate
import javax.inject.Inject
import javax.inject.Singleton

internal class NoEligibleUpdateException(channel: UpdateChannel) :
    IllegalStateException("No compatible APK release found for ${channel.storedValue} channel")

@Singleton
class UpdateRepository @Inject constructor(
    private val gitHubReleaseApi: GitHubReleaseApi
) {

    suspend fun getLatestUpdate(channel: UpdateChannel): Result<AppUpdate> {
        return runCatching {
            val owner = BuildConfig.GITHUB_OWNER
            val repo = BuildConfig.GITHUB_REPO

            // Mobile remains the repository's latest release. Both TV channels
            // select only dedicated TV tags from the release inventory.
            // The mobile app publishes far more often, so the newest TV release can be on a later page.
            var page = 1
            var releaseWithAsset: Pair<GitHubReleaseDto, GitHubAssetDto>? = null
            while (releaseWithAsset == null) {
                val response = gitHubReleaseApi.getReleases(owner = owner, repo = repo, page = page++)
                if (!response.isSuccessful) {
                    error("GitHub API error: ${response.code()}")
                }
                val releases = response.body() ?: error("Empty GitHub release response")
                if (releases.isEmpty()) throw NoEligibleUpdateException(channel)
                releaseWithAsset = ReleaseSelector
                    .eligibleReleases(releases, channel, requiredTagPrefix = "tv-v")
                    .firstNotNullOfOrNull { release ->
                        AbiSelector.chooseBestApkAsset(release.assets)?.let { asset ->
                            release to asset
                        }
                    }
            }
            val (dto, asset) = releaseWithAsset

            val tag = dto.tagName?.takeIf { it.isNotBlank() }
                ?: dto.name?.takeIf { it.isNotBlank() }
                ?: error("Release has no tag/name")

            AppUpdate(
                tag = tag,
                title = dto.name?.takeIf { it.isNotBlank() } ?: tag,
                notes = dto.body.orEmpty(),
                releaseUrl = dto.htmlUrl,
                assetName = asset.name,
                assetUrl = asset.browserDownloadUrl,
                assetSizeBytes = asset.size
            )
        }
    }
}
