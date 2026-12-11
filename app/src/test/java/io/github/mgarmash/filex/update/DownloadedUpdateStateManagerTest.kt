package io.github.mgarmash.filex.update

import android.content.Context
import io.github.mgarmash.filex.data.settings.DownloadedUpdate
import io.github.mgarmash.filex.data.settings.DownloadedUpdateVerificationFailure
import io.github.mgarmash.filex.data.settings.DownloadedUpdateVerificationFailureReason
import io.github.mgarmash.filex.data.settings.SettingsStore
import java.io.File
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class DownloadedUpdateStateManagerTest {
    private lateinit var context: Context
    private lateinit var settingsStore: SettingsStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        settingsStore = SettingsStore(context)
        runBlocking { settingsStore.clear() }
    }

    @After
    fun tearDown() {
        runBlocking { settingsStore.clear() }
        File(context.filesDir, "updates").listFiles().orEmpty().forEach { it.delete() }
    }

    @Test
    fun sweepDeletesStoredArtifactOnceTheRunningVersionHasAppliedIt() = runTest {
        val apk = managedApk("filex-0.4.0.apk").apply { writeBytes(byteArrayOf(1)) }
        settingsStore.setDownloadedUpdate(downloaded("0.4.0", 400, apk))

        manager(currentVersionName = "0.4.0", currentVersionCode = 400).sweep()

        assertFalse(apk.exists())
        assertNull(settingsStore.downloadedUpdate.first())
    }

    @Test
    fun sweepTurnsMissingStoredArtifactIntoPersistentFileMissingStatus() = runTest {
        val missing = managedApk("filex-0.4.1.apk")
        settingsStore.setDownloadedUpdate(downloaded("0.4.1", 401, missing))

        manager(currentVersionName = "0.4.0", currentVersionCode = 400).sweep()

        assertNull(settingsStore.downloadedUpdate.first())
        val failure = settingsStore.downloadedUpdateVerificationFailure.first()
        assertNotNull(failure)
        assertEquals("0.4.1", failure!!.versionName)
        assertEquals(DownloadedUpdateVerificationFailureReason.FILE_MISSING, failure.reason)
    }

    @Test
    fun sweepKeepsAStillInstallableUpgrade() = runTest {
        val apk = managedApk("filex-0.4.1.apk").apply { writeBytes(byteArrayOf(1)) }
        val downloaded = downloaded("0.4.1", 401, apk)
        settingsStore.setDownloadedUpdate(downloaded)

        manager(currentVersionName = "0.4.0", currentVersionCode = 400).sweep()

        assertTrue(apk.isFile)
        assertEquals(downloaded, settingsStore.downloadedUpdate.first())
        assertNull(settingsStore.downloadedUpdateVerificationFailure.first())
    }

    @Test
    fun sweepClearsVerificationFailureOnceThatVersionIsNoLongerAnUpgrade() = runTest {
        settingsStore.setDownloadedUpdateVerificationFailure(
            DownloadedUpdateVerificationFailure(
                versionName = "0.4.1",
                reason = DownloadedUpdateVerificationFailureReason.UNREADABLE,
                detectedAt = 123L,
            ),
        )

        manager(currentVersionName = "0.4.1", currentVersionCode = 401).sweep()

        assertNull(settingsStore.downloadedUpdateVerificationFailure.first())
    }

    private fun manager(currentVersionName: String, currentVersionCode: Int): DownloadedUpdateStateManager =
        DownloadedUpdateStateManager(
            settingsStore = settingsStore,
            apkStorage = UpdateApkStorage(context.filesDir, context.cacheDir),
            currentVersionName = currentVersionName,
            currentVersionCode = currentVersionCode,
        )

    private fun managedApk(name: String): File = File(File(context.filesDir, "updates"), name).also {
        it.parentFile?.mkdirs()
    }

    private fun downloaded(versionName: String, versionCode: Int, apk: File): DownloadedUpdate = DownloadedUpdate(
        versionName = versionName,
        versionCode = versionCode,
        tag = "v$versionName",
        apkPath = apk.absolutePath,
        sha256 = "a".repeat(64),
        size = 1L,
        downloadedAt = 123L,
    )
}
