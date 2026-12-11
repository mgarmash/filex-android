package io.github.mgarmash.filex.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ReleaseCatalogTest {
    @Test
    fun selectsHighestStableReleaseWithApkAndChecksum() {
        val selection = ReleaseCatalog.selectStableUpdate(
            releases = listOf(
                release("v0.3.0", apkVersion = "0.3.0"),
                release("v0.4.0", apkVersion = "0.4.0"),
                release("v0.5.0-beta.1", prerelease = true, apkVersion = "0.5.0-beta.1"),
                release("v0.6.0", draft = true, apkVersion = "0.6.0"),
            ),
            currentVersionName = "0.3.0",
            currentVersionCode = 300,
        )

        val available = selection as UpdateSelection.Available
        assertEquals("0.4.0", available.update.versionName)
        assertEquals(400, available.update.versionCode)
        assertEquals("filex-0.4.0.apk", available.update.apkAsset.name)
        assertEquals("filex-0.4.0.apk.sha256", available.update.checksumAsset.name)
    }

    @Test
    fun stableReleaseIsAnUpgradeFromSameNumberedDevBuild() {
        val selection = ReleaseCatalog.selectStableUpdate(
            releases = listOf(release("v0.4.0", apkVersion = "0.4.0")),
            currentVersionName = "0.4.0-dev",
            currentVersionCode = 400,
        )

        assertTrue(selection is UpdateSelection.Available)
    }


    @Test
    fun semverPrereleaseTagIsNotStableEvenWhenGithubFlagIsFalse() {
        val selection = ReleaseCatalog.selectStableUpdate(
            releases = listOf(release("v0.4.0-beta.1", prerelease = false, apkVersion = "0.4.0-beta.1")),
            currentVersionName = "0.3.0",
            currentVersionCode = 300,
        )

        assertEquals(UpdateSelection.UpToDate, selection)
    }

    @Test
    fun equalOrOlderReleasesAreNotOffered() {
        val selection = ReleaseCatalog.selectStableUpdate(
            releases = listOf(
                release("v0.3.0", apkVersion = "0.3.0"),
                release("v0.2.9", apkVersion = "0.2.9"),
            ),
            currentVersionName = "0.3.0",
            currentVersionCode = 300,
        )

        assertEquals(UpdateSelection.UpToDate, selection)
    }

    @Test
    fun lowerAndroidVersionCodeIsNeverOfferedEvenWhenVersionTextLooksNewer() {
        val selection = ReleaseCatalog.selectStableUpdate(
            releases = listOf(release("v0.4.0", apkVersion = "0.4.0")),
            currentVersionName = "0.3.0-local",
            currentVersionCode = 999,
        )

        assertEquals(UpdateSelection.UpToDate, selection)
    }

    @Test
    fun newestIncompleteReleaseDoesNotHideAnOlderInstallableUpgrade() {
        val incompleteNewest = release("v0.5.0", apkVersion = "0.5.0").let { releaseInfo ->
            releaseInfo.copy(assets = releaseInfo.assets.filter { it.name.endsWith(".apk") })
        }
        val selection = ReleaseCatalog.selectStableUpdate(
            releases = listOf(incompleteNewest, release("v0.4.0", apkVersion = "0.4.0")),
            currentVersionName = "0.3.0",
            currentVersionCode = 300,
        )

        val available = selection as UpdateSelection.Available
        assertEquals("0.4.0", available.update.versionName)
    }

    @Test
    fun newerReleaseWithoutAnyApkIsReportedAsIncompatible() {
        val noApk = release("v0.5.0", apkVersion = "0.5.0").copy(assets = emptyList())
        val selection = ReleaseCatalog.selectStableUpdate(
            releases = listOf(noApk),
            currentVersionName = "0.3.0",
            currentVersionCode = 300,
        )

        assertEquals(UpdateSelection.NoCompatibleAsset, selection)
    }


    @Test
    fun similarlyNamedApkIsNotAcceptedAsTheExactArtifact() {
        val wrongName = ReleaseInfo(
            tag = "v0.4.0",
            prerelease = false,
            draft = false,
            htmlUrl = null,
            assets = listOf(
                ReleaseAsset(1L, "filex-0.4.0-arm64.apk", "https://api.github.com/assets/wrong", 10_000L),
                ReleaseAsset(2L, "filex-0.4.0-arm64.apk.sha256", "https://api.github.com/assets/wrong-sha", 100L),
            ),
        )

        val selection = ReleaseCatalog.selectStableUpdate(
            releases = listOf(wrongName),
            currentVersionName = "0.3.0",
            currentVersionCode = 300,
        )

        assertEquals(UpdateSelection.NoCompatibleAsset, selection)
    }

    @Test
    fun semanticVersionsOrderStableAheadOfPrerelease() {
        val dev = SemanticVersion.parse("0.4.0-dev")!!
        val stable = SemanticVersion.parse("0.4.0")!!
        val betaTwo = SemanticVersion.parse("0.4.0-beta.2")!!
        val betaTen = SemanticVersion.parse("0.4.0-beta.10")!!

        assertTrue(stable > dev)
        assertTrue(betaTen > betaTwo)
    }

    private fun release(
        tag: String,
        apkVersion: String,
        prerelease: Boolean = false,
        draft: Boolean = false,
    ): ReleaseInfo {
        val apkName = "filex-$apkVersion.apk"
        return ReleaseInfo(
            tag = tag,
            prerelease = prerelease,
            draft = draft,
            htmlUrl = "https://github.com/mgarmash/filex-android/releases/tag/$tag",
            assets = listOf(
                ReleaseAsset(1L, apkName, "https://api.github.com/assets/$apkName", 10_000L),
                ReleaseAsset(2L, "$apkName.sha256", "https://api.github.com/assets/$apkName.sha256", 100L),
            ),
        )
    }
}
