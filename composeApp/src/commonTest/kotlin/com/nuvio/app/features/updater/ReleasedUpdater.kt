package com.nuvio.app.features.updater

import kotlinx.serialization.json.Json

/**
 * The version parser and release selection exactly as released in v1.1.0-nuviodv.53, to check what installed apps make of a
 * new release. Do not update it with the app; delete it once no installed app is that old.
 */
internal object ReleasedUpdater {
    internal data class SemanticVersion(
        val major: Long,
        val minor: Long,
        val patch: Long,
        val prerelease: List<String>
    ) : Comparable<SemanticVersion> {
        // NuvioDV publishes full releases as `<upstream>-nuviodv.N`: N counts our releases, it does not mark a beta.
        val isPrerelease: Boolean
            get() = prerelease.isNotEmpty() && prerelease.first() != "nuviodv"

        override fun compareTo(other: SemanticVersion): Int {
            compareValues(major, other.major).takeIf { it != 0 }?.let { return it }
            compareValues(minor, other.minor).takeIf { it != 0 }?.let { return it }
            compareValues(patch, other.patch).takeIf { it != 0 }?.let { return it }

            if (prerelease.isEmpty() && other.prerelease.isEmpty()) return 0
            if (prerelease.isEmpty()) return 1
            if (other.prerelease.isEmpty()) return -1

            val sharedSize = minOf(prerelease.size, other.prerelease.size)
            for (index in 0 until sharedSize) {
                comparePrereleaseIdentifier(
                    prerelease[index],
                    other.prerelease[index]
                ).takeIf { it != 0 }?.let { return it }
            }
            return compareValues(prerelease.size, other.prerelease.size)
        }

        private fun comparePrereleaseIdentifier(left: String, right: String): Int {
            val leftNumeric = left.all(Char::isDigit)
            val rightNumeric = right.all(Char::isDigit)

            if (leftNumeric && rightNumeric) {
                val normalizedLeft = left.trimStart('0').ifEmpty { "0" }
                val normalizedRight = right.trimStart('0').ifEmpty { "0" }
                compareValues(normalizedLeft.length, normalizedRight.length)
                    .takeIf { it != 0 }
                    ?.let { return it }
                return normalizedLeft.compareTo(normalizedRight)
            }
            if (leftNumeric) return -1
            if (rightNumeric) return 1
            return left.compareTo(right)
        }
    }

    internal object VersionUtils {
        private val versionPattern = Regex(
            "^(\\d+)\\.(\\d+)\\.(\\d+)" +
                "(?:-([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?" +
                "(?:\\+[0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*)?$"
        )

        fun normalize(raw: String?): String {
            if (raw.isNullOrBlank()) return ""
            return raw.trim().removePrefix("v").removePrefix("V")
        }

        fun parse(raw: String?): SemanticVersion? {
            val match = versionPattern.matchEntire(normalize(raw)) ?: return null
            return SemanticVersion(
                major = match.groupValues[1].toLongOrNull() ?: return null,
                minor = match.groupValues[2].toLongOrNull() ?: return null,
                patch = match.groupValues[3].toLongOrNull() ?: return null,
                prerelease = match.groupValues[4]
                    .takeIf(String::isNotEmpty)
                    ?.split('.')
                    .orEmpty()
            )
        }

        fun isPrerelease(raw: String?): Boolean = parse(raw)?.isPrerelease == true

        fun isRemoteNewer(remote: String?, local: String?): Boolean {
            val remoteVersion = parse(remote) ?: return false
            val localVersion = parse(local) ?: return false
            return remoteVersion > localVersion
        }
    }

    internal object ReleaseSelector {
        private val prereleaseNamePattern = Regex(
            "(?:^|[\\s._-])(alpha|beta|rc|preview)(?:[\\s._-]|$)",
            RegexOption.IGNORE_CASE
        )

        fun eligibleReleases(
            releases: List<GitHubReleaseDto>,
            channel: UpdateChannel
        ): List<GitHubReleaseDto> = releases
            .asSequence()
            .filterNot(GitHubReleaseDto::draft)
            .mapNotNull { release ->
                val version = releaseVersion(release) ?: return@mapNotNull null
                ReleaseCandidate(
                    release = release,
                    version = version,
                    prerelease = isPrerelease(release, version)
                )
            }
            .filter { candidate -> channel == UpdateChannel.BETA || !candidate.prerelease }
            .sortedByDescending(ReleaseCandidate::version)
            .map(ReleaseCandidate::release)
            .toList()

        private fun releaseVersion(release: GitHubReleaseDto): SemanticVersion? =
            VersionUtils.parse(release.tagName) ?: VersionUtils.parse(release.name)

        private fun isPrerelease(
            release: GitHubReleaseDto,
            version: SemanticVersion
        ): Boolean = release.prerelease ||
            version.isPrerelease ||
            prereleaseNamePattern.containsMatchIn(release.name.orEmpty())

        private data class ReleaseCandidate(
            val release: GitHubReleaseDto,
            val version: SemanticVersion,
            val prerelease: Boolean
        )
    }

    internal object AppUpdaterRepository {
        private val json = Json {
            ignoreUnknownKeys = true
            isLenient = true
        }

        internal fun selectUpdate(
            responseBody: String,
            channel: UpdateChannel,
            supportedAbis: List<String>,
        ): AppUpdate? {
            val releases = when (channel) {
                UpdateChannel.STABLE -> listOf(json.decodeFromString<GitHubReleaseDto>(responseBody))
                UpdateChannel.BETA -> json.decodeFromString<List<GitHubReleaseDto>>(responseBody)
            }
            return ReleaseSelector.eligibleReleases(releases, channel).firstNotNullOfOrNull { release ->
                val asset = chooseBestApkAsset(release.assets, supportedAbis) ?: return@firstNotNullOfOrNull null
                val tag = release.tagName?.takeIf { VersionUtils.parse(it) != null }
                    ?: release.name.orEmpty()
                AppUpdate(
                    tag = tag,
                    title = release.name?.takeIf { it.isNotBlank() } ?: tag,
                    notes = release.body.orEmpty(),
                    releaseUrl = release.htmlUrl,
                    assetName = asset.name,
                    assetUrl = asset.browserDownloadUrl,
                    assetSizeBytes = asset.size,
                )
            }
        }

        private fun chooseBestApkAsset(
            assets: List<GitHubAssetDto>,
            supportedAbis: List<String>,
        ): GitHubAssetDto? {
            val apkAssets = assets.filter { asset ->
                asset.name.endsWith(".apk", ignoreCase = true) ||
                    asset.contentType == "application/vnd.android.package-archive"
            }
            for (abi in supportedAbis) {
                apkAssets.firstOrNull { it.name.contains(abi, ignoreCase = true) }?.let { return it }
            }
            return apkAssets.firstOrNull { asset ->
                val name = asset.name.lowercase()
                name.contains("universal") || name.contains("all")
            } ?: apkAssets.firstOrNull()
        }
    }
}
