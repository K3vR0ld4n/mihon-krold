package tachiyomi.domain.release.interactor

import dev.zacsweers.metro.Inject
import tachiyomi.domain.release.model.Release
import tachiyomi.domain.release.service.ReleaseService

@Inject
class GetApplicationRelease(
    private val service: ReleaseService,
) {
    suspend fun await(arguments: Arguments): Result {
        val release = service.latest(arguments) ?: return Result.NoNewUpdate

        // Check if latest version is different from current version
        val isNewVersion = isNewVersion(
            arguments.isNightly,
            arguments.commitCount,
            arguments.versionName,
            release.version,
        )
        return when {
            isNewVersion -> Result.NewUpdate(release)
            else -> Result.NoNewUpdate
        }
    }

    private fun isNewVersion(
        isNightly: Boolean,
        commitCount: Int,
        versionName: String,
        versionTag: String,
    ): Boolean {
        return if (isNightly) {
            // Nightly builds: based on releases in "mihonapp/mihon-preview" repo
            // tagged as something like "r1234"
            val newVersion = versionTag.replace("[^\\d.]".toRegex(), "")
            newVersion.toInt() > commitCount
        } else {
            // Release builds: supports standard SemVer (v0.21.3) and fork revisions (v0.21.3-krold.2)
            val newSemVer = parseVersionParts(versionTag)
            val oldSemVer = parseVersionParts(versionName)

            for (index in newSemVer.indices) {
                if (newSemVer[index] != oldSemVer[index]) {
                    return newSemVer[index] > oldSemVer[index]
                }
            }

            false
        }
    }

    private fun parseVersionParts(version: String): List<Int> {
        val base = version.substringBefore('-')
        val suffix = version.substringAfter('-', missingDelimiterValue = "")
        val baseParts = base.replace("[^\\d.]".toRegex(), "")
            .split(".")
            .mapNotNull { it.toIntOrNull() }
        val forkRevision = FORK_REVISION_REGEX.find(suffix)?.value?.toIntOrNull() ?: 0
        return listOf(
            baseParts.getOrElse(0) { 0 },
            baseParts.getOrElse(1) { 0 },
            baseParts.getOrElse(2) { 0 },
            forkRevision,
        )
    }

    data class Arguments(
        val isFoss: Boolean,
        val isNightly: Boolean,
        val commitCount: Int,
        val versionName: String,
        val repository: String,
        val forceCheck: Boolean = false,
    )

    sealed interface Result {
        data class NewUpdate(val release: Release) : Result
        data object NoNewUpdate : Result
        data object OsTooOld : Result
    }

    companion object {
        private val FORK_REVISION_REGEX = Regex("\\d+")
    }
}
