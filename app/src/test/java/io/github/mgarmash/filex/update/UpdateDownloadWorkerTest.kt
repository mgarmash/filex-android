package io.github.mgarmash.filex.update

import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import io.github.mgarmash.filex.data.settings.DownloadedUpdateVerificationFailure
import io.github.mgarmash.filex.data.settings.DownloadedUpdateVerificationFailureReason
import io.github.mgarmash.filex.data.settings.SettingsStore
import java.io.File
import java.security.MessageDigest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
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
class UpdateDownloadWorkerTest {
    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var settingsStore: SettingsStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        server = MockWebServer()
        server.start()
        settingsStore = SettingsStore(context)
    }

    @After
    fun tearDown() {
        UpdateDownloadWorker.clientFactory = null
        UpdateDownloadWorker.verifierFactory = null
        UpdateDownloadWorker.notifierFactory = null
        UpdateDownloadWorker.settingsStoreFactory = null
        runBlocking { settingsStore.clear() }
        File(context.filesDir, "updates").listFiles().orEmpty().forEach { it.delete() }
        File(context.cacheDir, "updates").listFiles().orEmpty().forEach { it.delete() }
        server.shutdown()
    }

    @Test
    fun checksumMismatchFailsAndLeavesNoInstallableApk() = runTest {
        settingsStore.clear()
        server.enqueue(MockResponse().setResponseCode(200).setBody("${"0".repeat(64)}  filex-0.4.0.apk\n"))
        server.enqueue(MockResponse().setResponseCode(200).setBody("payload"))
        val update = update()

        val result = worker(update).doWork()

        assertTrue(result is ListenableWorker.Result.Failure)
        assertEquals(UpdateDownloadError.CHECKSUM_MISMATCH.name, result.outputData.getString(UpdateDownloadWorker.KEY_ERROR))
        assertNull(settingsStore.downloadedUpdate.first())
        assertTrue(File(context.filesDir, "updates").listFiles().orEmpty().none { it.extension == "apk" })
        assertTrue(File(context.cacheDir, "updates").listFiles().orEmpty().none { it.extension == "apk" })
        assertEquals(listOf("/sha256", "/apk"), listOf(server.takeRequest().path, server.takeRequest().path))
    }

    @Test
    fun malformedChecksumDoesNotDownloadApk() = runTest {
        settingsStore.clear()
        server.enqueue(MockResponse().setResponseCode(200).setBody("not-a-sha256\n"))

        val result = worker(update()).doWork()

        assertTrue(result is ListenableWorker.Result.Failure)
        assertEquals(UpdateDownloadError.CHECKSUM_MISSING.name, result.outputData.getString(UpdateDownloadWorker.KEY_ERROR))
        assertEquals(1, server.requestCount)
        assertNull(settingsStore.downloadedUpdate.first())
    }

    @Test
    fun verifiedDownloadIsRecordedForInstallPrompt() = runTest {
        settingsStore.clear()
        settingsStore.setDownloadedUpdateVerificationFailure(
            DownloadedUpdateVerificationFailure(
                versionName = "0.3.0",
                reason = DownloadedUpdateVerificationFailureReason.UNREADABLE,
                detectedAt = 123L,
            ),
        )
        val payload = "payload".toByteArray()
        server.enqueue(MockResponse().setResponseCode(200).setBody("${sha256(payload)}  filex-0.4.0.apk\n"))
        server.enqueue(MockResponse().setResponseCode(200).setBody(String(payload, Charsets.ISO_8859_1)))
        UpdateDownloadWorker.verifierFactory = { appContext ->
            object : ApkSignatureVerifier(appContext) {
                override fun verifyDownloadedApk(apk: File, expectedVersionCode: Int?): ApkVerificationResult = ApkVerificationResult.MATCH
            }
        }
        val update = update()

        val result = worker(update).doWork()

        assertTrue(result is ListenableWorker.Result.Success)
        val recorded = settingsStore.downloadedUpdate.first()
        assertNotNull(recorded)
        assertNull(settingsStore.downloadedUpdateVerificationFailure.first())
        assertEquals("0.4.0", recorded!!.versionName)
        assertEquals(400, recorded.versionCode)
        assertEquals(sha256(payload), recorded.sha256)
        assertEquals(payload.size.toLong(), recorded.size)
        val apk = File(recorded.apkPath)
        assertTrue(apk.isFile)
        assertEquals("filex-0.4.0.apk", apk.name)
        assertEquals(File(context.filesDir, "updates").canonicalFile, apk.parentFile?.canonicalFile)
        assertFalse(apk.absolutePath.startsWith(context.cacheDir.absolutePath + File.separator))
    }

    @Test
    fun verifiedDownloadSupersedesOlderApksAndPartialDownloads() = runTest {
        settingsStore.clear()
        val updatesDir = File(context.filesDir, "updates").apply { mkdirs() }
        val oldApk = File(updatesDir, "filex-0.3.0.apk").apply { writeBytes(byteArrayOf(1)) }
        val orphanPart = File(updatesDir, "filex-0.3.0.apk.part").apply { writeBytes(byteArrayOf(2)) }
        val payload = "payload".toByteArray()
        server.enqueue(MockResponse().setResponseCode(200).setBody("${sha256(payload)}  filex-0.4.0.apk\n"))
        server.enqueue(MockResponse().setResponseCode(200).setBody(String(payload, Charsets.ISO_8859_1)))

        val result = worker(update()).doWork()

        assertTrue(result is ListenableWorker.Result.Success)
        assertTrue(File(updatesDir, "filex-0.4.0.apk").isFile)
        assertFalse(oldApk.exists())
        assertFalse(orphanPart.exists())
    }

    private fun update(): AvailableUpdate {
        val apkName = "filex-0.4.0.apk"
        return AvailableUpdate(
            versionName = "0.4.0",
            versionCode = 400,
            tag = "v0.4.0",
            apkAsset = ReleaseAsset(1L, apkName, server.url("/apk").toString(), 7L),
            checksumAsset = ReleaseAsset(2L, "$apkName.sha256", server.url("/sha256").toString(), 80L),
            releaseUrl = null,
        )
    }

    private fun worker(update: AvailableUpdate): UpdateDownloadWorker {
        UpdateDownloadWorker.clientFactory = {
            GitHubReleasesClient(
                okHttp = OkHttpClient(),
                userAgent = "filex-android-test",
                apiBaseUrl = server.url("/"),
            )
        }
        UpdateDownloadWorker.notifierFactory = ::UpdateNotifier
        UpdateDownloadWorker.settingsStoreFactory = { settingsStore }
        UpdateDownloadWorker.verifierFactory = { appContext ->
            object : ApkSignatureVerifier(appContext) {
                override fun verifyDownloadedApk(apk: File, expectedVersionCode: Int?): ApkVerificationResult = ApkVerificationResult.MATCH
            }
        }
        return TestListenableWorkerBuilder<UpdateDownloadWorker>(context)
            .setInputData(
                workDataOf(
                    UpdateDownloadWorker.KEY_VERSION_NAME to update.versionName,
                    UpdateDownloadWorker.KEY_VERSION_CODE to update.versionCode,
                    UpdateDownloadWorker.KEY_TAG to update.tag,
                    UpdateDownloadWorker.KEY_APK_NAME to update.apkAsset.name,
                    UpdateDownloadWorker.KEY_APK_URL to update.apkAsset.apiUrl,
                    UpdateDownloadWorker.KEY_APK_SIZE to update.apkAsset.size,
                    UpdateDownloadWorker.KEY_CHECKSUM_NAME to update.checksumAsset.name,
                    UpdateDownloadWorker.KEY_CHECKSUM_URL to update.checksumAsset.apiUrl,
                ),
            )
            .build()
    }

    private fun sha256(bytes: ByteArray): String =
        MessageDigest.getInstance("SHA-256").digest(bytes).joinToString("") { byte -> "%02x".format(byte) }
}
