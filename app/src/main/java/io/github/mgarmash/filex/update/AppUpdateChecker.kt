package io.github.mgarmash.filex.update

const val RELEASE_APPLICATION_ID = "io.github.mgarmash.filex"

fun interface AppUpdateChecker {
    suspend fun check(currentVersionName: String, currentVersionCode: Int): UpdateSelection
}

class GitHubAppUpdateChecker(
    private val client: GitHubReleasesClient,
) : AppUpdateChecker {
    override suspend fun check(currentVersionName: String, currentVersionCode: Int): UpdateSelection =
        ReleaseCatalog.selectStableUpdate(
            releases = client.listReleases(),
            currentVersionName = currentVersionName,
            currentVersionCode = currentVersionCode,
        )
}
