package com.nuvio.tv.updater

import com.nuvio.tv.data.remote.dto.GitHubReleaseDto

/**
 * The version parser and release selection exactly as released in tv-v1.1.1-nuviodv.3, to check what installed apps make of a
 * new release. Do not update it with the app; delete it once no installed app is that old.
 */
internal object ReleasedUpdater {
    internal data class SemanticVersion(
        val major: Long,
        val minor: Long,
        val patch: Long,
        val prerelease: List<String>
    ) : Comparable<SemanticVersion> {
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
            return raw.trim().removePrefix("tv-").removePrefix("v").removePrefix("V")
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

        fun isPrerelease(raw: String?): Boolean = parse(raw)?.prerelease?.isNotEmpty() == true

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
            channel: UpdateChannel,
            requiredTagPrefix: String = ""
        ): List<GitHubReleaseDto> = releases
            .asSequence()
            .filterNot(GitHubReleaseDto::draft)
            .filter { it.tagName.orEmpty().startsWith(requiredTagPrefix) }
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
            (version.prerelease.isNotEmpty() && !isStableForkRevision(version)) ||
            prereleaseNamePattern.containsMatchIn(release.name.orEmpty())

        private fun isStableForkRevision(version: SemanticVersion): Boolean =
            version.prerelease.size == 2 && version.prerelease[0] == "nuviodv" &&
                version.prerelease[1].all(Char::isDigit)

        private data class ReleaseCandidate(
            val release: GitHubReleaseDto,
            val version: SemanticVersion,
            val prerelease: Boolean
        )
    }
}
