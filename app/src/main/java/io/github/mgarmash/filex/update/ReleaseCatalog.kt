package io.github.mgarmash.filex.update

data class ReleaseAsset(
    val id: Long,
    val name: String,
    val apiUrl: String,
    val size: Long,
)

data class ReleaseInfo(
    val tag: String,
    val prerelease: Boolean,
    val draft: Boolean,
    val htmlUrl: String?,
    val assets: List<ReleaseAsset>,
)

data class AvailableUpdate(
    val versionName: String,
    val versionCode: Int,
    val tag: String,
    val apkAsset: ReleaseAsset,
    val checksumAsset: ReleaseAsset,
    val releaseUrl: String?,
)

sealed interface UpdateSelection {
    data class Available(val update: AvailableUpdate) : UpdateSelection
    data object UpToDate : UpdateSelection
    data object NoCompatibleAsset : UpdateSelection
}

object ReleaseCatalog {
    fun selectStableUpdate(
        releases: List<ReleaseInfo>,
        currentVersionName: String,
        currentVersionCode: Int,
    ): UpdateSelection {
        val currentVersion = SemanticVersion.parse(currentVersionName)
        val candidates = releases
            .asSequence()
            .filter { !it.draft && !it.prerelease }
            .mapNotNull { release ->
                val versionName = release.tag.removePrefix("v").removePrefix("V")
                val version = SemanticVersion.parse(versionName) ?: return@mapNotNull null
                Candidate(release, versionName, version)
            }
            .filter { it.version.prerelease == null }
            .filter { candidate ->
                isUpgrade(
                    candidate = candidate.version,
                    current = currentVersion,
                    currentVersionCode = currentVersionCode,
                )
            }
            .sortedByDescending { it.version }
            .toList()

        if (candidates.isEmpty()) return UpdateSelection.UpToDate

        for (candidate in candidates) {
            val expectedApkName = "filex-${candidate.versionName}.apk"
            val apk = candidate.release.assets.firstOrNull { it.name == expectedApkName } ?: continue
            val checksum = candidate.release.assets.firstOrNull { it.name == "${apk.name}.sha256" } ?: continue
            return UpdateSelection.Available(
                AvailableUpdate(
                    versionName = candidate.versionName,
                    versionCode = candidate.version.versionCode(),
                    tag = candidate.release.tag,
                    apkAsset = apk,
                    checksumAsset = checksum,
                    releaseUrl = candidate.release.htmlUrl,
                ),
            )
        }
        return UpdateSelection.NoCompatibleAsset
    }

    fun isVersionNameUpgrade(
        candidateVersionName: String,
        currentVersionName: String,
        currentVersionCode: Int,
    ): Boolean {
        val candidate = SemanticVersion.parse(candidateVersionName) ?: return false
        return isUpgrade(
            candidate = candidate,
            current = SemanticVersion.parse(currentVersionName),
            currentVersionCode = currentVersionCode,
        )
    }

    internal fun isUpgrade(
        candidate: SemanticVersion,
        current: SemanticVersion?,
        currentVersionCode: Int,
    ): Boolean {
        if (candidate.versionCode() < currentVersionCode) return false
        if (current == null) return candidate.versionCode() > currentVersionCode
        return candidate > current
    }

    private data class Candidate(
        val release: ReleaseInfo,
        val versionName: String,
        val version: SemanticVersion,
    )
}

internal data class SemanticVersion(
    val major: Int,
    val minor: Int,
    val patch: Int,
    val prerelease: String?,
) : Comparable<SemanticVersion> {
    fun versionCode(): Int = major * 10_000 + minor * 100 + patch

    override fun compareTo(other: SemanticVersion): Int {
        compareValues(major, other.major).takeIf { it != 0 }?.let { return it }
        compareValues(minor, other.minor).takeIf { it != 0 }?.let { return it }
        compareValues(patch, other.patch).takeIf { it != 0 }?.let { return it }
        if (prerelease == other.prerelease) return 0
        if (prerelease == null) return 1
        if (other.prerelease == null) return -1
        return comparePrerelease(prerelease, other.prerelease)
    }

    companion object {
        private val VERSION_REGEX = Regex(
            "^(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)\\.(0|[1-9][0-9]*)" +
                "(?:-([0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*))?(?:\\+[0-9A-Za-z-]+(?:\\.[0-9A-Za-z-]+)*)?$",
        )

        fun parse(raw: String): SemanticVersion? {
            val match = VERSION_REGEX.matchEntire(raw.trim().removePrefix("v").removePrefix("V")) ?: return null
            return SemanticVersion(
                major = match.groupValues[1].toIntOrNull() ?: return null,
                minor = match.groupValues[2].toIntOrNull() ?: return null,
                patch = match.groupValues[3].toIntOrNull() ?: return null,
                prerelease = match.groupValues[4].takeUnless { it.isEmpty() },
            )
        }

        private fun comparePrerelease(left: String, right: String): Int {
            val leftParts = left.split('.')
            val rightParts = right.split('.')
            val common = minOf(leftParts.size, rightParts.size)
            for (index in 0 until common) {
                val result = comparePrereleaseIdentifier(leftParts[index], rightParts[index])
                if (result != 0) return result
            }
            return compareValues(leftParts.size, rightParts.size)
        }

        private fun comparePrereleaseIdentifier(left: String, right: String): Int {
            val leftNumeric = left.all(Char::isDigit)
            val rightNumeric = right.all(Char::isDigit)
            return when {
                leftNumeric && rightNumeric -> compareValues(left.toBigInteger(), right.toBigInteger())
                leftNumeric -> -1
                rightNumeric -> 1
                else -> compareValues(left, right)
            }
        }
    }
}
