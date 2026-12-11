package io.github.mgarmash.filex.update

import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.mgarmash.filex.FilexApp
import io.github.mgarmash.filex.data.settings.DownloadedUpdate
import io.github.mgarmash.filex.data.settings.SettingsStore
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

enum class UpdateDownloadError {
    NETWORK,
    SERVER,
    CHECKSUM_MISSING,
    CHECKSUM_MISMATCH,
    PACKAGE_MISMATCH,
    SIGNATURE_MISMATCH,
    VERSION_MISMATCH,
    UNREADABLE,
    WRITE_FAILED,
}

private class ExpectedDownloadFailure(val error: UpdateDownloadError) : Exception()

class UpdateDownloadWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val update = inputUpdate() ?: return failure(UpdateDownloadError.UNREADABLE)
        val container = (applicationContext as? FilexApp)?.container
        val client = clientFactory?.invoke(applicationContext)
            ?: container?.githubReleasesClient
            ?: error("Update download client is unavailable")
        val verifier = verifierFactory?.invoke(applicationContext)
            ?: container?.apkSignatureVerifier
            ?: error("Update APK verifier is unavailable")
        val notifier = notifierFactory?.invoke(applicationContext)
            ?: container?.updateNotifier
            ?: UpdateNotifier(applicationContext)
        val settingsStore = settingsStoreFactory?.invoke(applicationContext)
            ?: container?.settingsStore
            ?: error("Update settings store is unavailable")
        val apkStorage = container?.updateApkStorage ?: UpdateApkStorage(applicationContext.filesDir, applicationContext.cacheDir)
        val updatesDir = apkStorage.updatesDir
        val finalFile = File(updatesDir, "filex-${update.versionName}.apk")
        val partialFile = File(updatesDir, "${finalFile.name}.part")
        var bytesDone = 0L

        try {
            updatesDir.mkdirs()
            finalFile.delete()
            partialFile.delete()
            setForeground(foregroundInfo(notifier.progressNotification(update, 0L)))

            val checksumText = client.downloadAssetText(update.checksumAsset)
            val expectedSha256 = parseSha256Checksum(checksumText)
                ?: throw ExpectedDownloadFailure(UpdateDownloadError.CHECKSUM_MISSING)
            val digest = MessageDigest.getInstance("SHA-256")
            var lastReportedPercent = -1

            client.downloadAsset(update.apkAsset) { input ->
                partialFile.outputStream().use { output ->
                    val buffer = ByteArray(DOWNLOAD_BUFFER_BYTES)
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        currentCoroutineContext().ensureActive()
                        digest.update(buffer, 0, read)
                        output.write(buffer, 0, read)
                        bytesDone += read
                        if (bytesDone > MAX_UPDATE_BYTES) throw IOException("update APK is too large")
                        val percent = if (update.apkAsset.size > 0) {
                            ((bytesDone * 100) / update.apkAsset.size).toInt()
                        } else {
                            0
                        }
                        if (percent != lastReportedPercent) {
                            lastReportedPercent = percent
                            setProgressAsync(
                                workDataOf(
                                    PROGRESS_BYTES to bytesDone,
                                    PROGRESS_PERCENT to percent,
                                ),
                            )
                            setForegroundAsync(foregroundInfo(notifier.progressNotification(update, bytesDone)))
                        }
                    }
                }
            }

            if (update.apkAsset.size > 0 && bytesDone != update.apkAsset.size) {
                throw ExpectedDownloadFailure(UpdateDownloadError.CHECKSUM_MISMATCH)
            }
            val actualSha256 = digest.digest().joinToString("") { byte -> "%02x".format(byte) }
            if (!actualSha256.equals(expectedSha256, ignoreCase = true)) {
                throw ExpectedDownloadFailure(UpdateDownloadError.CHECKSUM_MISMATCH)
            }
            if (!partialFile.renameTo(finalFile)) {
                throw ExpectedDownloadFailure(UpdateDownloadError.WRITE_FAILED)
            }

            val verification = verifier.verifyDownloadedApk(finalFile, update.versionCode)
            val logMessage = "update APK verification after download; version=${update.versionName} " +
                "result=$verification fileExists=${finalFile.isFile}"
            container?.appLog?.w(TAG, logMessage)
            when (verification) {
                ApkVerificationResult.MATCH -> Unit
                ApkVerificationResult.PACKAGE_MISMATCH -> throw ExpectedDownloadFailure(UpdateDownloadError.PACKAGE_MISMATCH)
                ApkVerificationResult.SIGNATURE_MISMATCH -> throw ExpectedDownloadFailure(UpdateDownloadError.SIGNATURE_MISMATCH)
                ApkVerificationResult.VERSION_MISMATCH -> throw ExpectedDownloadFailure(UpdateDownloadError.VERSION_MISMATCH)
                ApkVerificationResult.UNREADABLE -> throw ExpectedDownloadFailure(UpdateDownloadError.UNREADABLE)
            }

            apkStorage.deleteSuperseded(finalFile)
            settingsStore.setDownloadedUpdateState(
                update = DownloadedUpdate(
                    versionName = update.versionName,
                    versionCode = update.versionCode,
                    tag = update.tag,
                    apkPath = finalFile.absolutePath,
                    sha256 = actualSha256,
                    size = bytesDone,
                    downloadedAt = System.currentTimeMillis(),
                ),
                verificationFailure = null,
            )
            notifier.showReady(update)
            return Result.success(workDataOf(KEY_VERSION_NAME to update.versionName))
        } catch (error: CancellationException) {
            throw error
        } catch (error: ExpectedDownloadFailure) {
            finalFile.delete()
            return failure(error.error)
        } catch (error: GitHubApiException) {
            finalFile.delete()
            return if (error.status >= 500 && runAttemptCount < MAX_RETRIES) Result.retry() else failure(UpdateDownloadError.SERVER)
        } catch (error: IOException) {
            finalFile.delete()
            return if (runAttemptCount < MAX_RETRIES) Result.retry() else failure(UpdateDownloadError.NETWORK)
        } finally {
            partialFile.delete()
            notifier.cancelProgress()
        }
    }

    private fun inputUpdate(): AvailableUpdate? {
        val versionName = inputData.getString(KEY_VERSION_NAME)?.takeUnless { it.isBlank() } ?: return null
        val versionCode = inputData.getInt(KEY_VERSION_CODE, 0).takeIf { it > 0 } ?: return null
        val parsedVersion = SemanticVersion.parse(versionName)?.takeIf { it.prerelease == null } ?: return null
        if (parsedVersion.versionCode() != versionCode) return null
        val tag = inputData.getString(KEY_TAG)?.takeUnless { it.isBlank() } ?: return null
        val apkName = inputData.getString(KEY_APK_NAME)?.takeUnless { it.isBlank() } ?: return null
        val apkUrl = inputData.getString(KEY_APK_URL)?.takeUnless { it.isBlank() } ?: return null
        val checksumName = inputData.getString(KEY_CHECKSUM_NAME)?.takeUnless { it.isBlank() } ?: return null
        val checksumUrl = inputData.getString(KEY_CHECKSUM_URL)?.takeUnless { it.isBlank() } ?: return null
        if (apkName != "filex-$versionName.apk" || checksumName != "$apkName.sha256") return null
        return AvailableUpdate(
            versionName = versionName,
            versionCode = versionCode,
            tag = tag,
            apkAsset = ReleaseAsset(id = 0L, name = apkName, apiUrl = apkUrl, size = inputData.getLong(KEY_APK_SIZE, 0L)),
            checksumAsset = ReleaseAsset(id = 0L, name = checksumName, apiUrl = checksumUrl, size = 0L),
            releaseUrl = inputData.getString(KEY_RELEASE_URL),
        )
    }

    private fun foregroundInfo(notification: android.app.Notification): ForegroundInfo =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                UpdateNotifier.PROGRESS_NOTIFICATION_ID,
                notification,
                ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC,
            )
        } else {
            ForegroundInfo(UpdateNotifier.PROGRESS_NOTIFICATION_ID, notification)
        }

    private fun failure(error: UpdateDownloadError): Result =
        Result.failure(workDataOf(KEY_ERROR to error.name))

    companion object {
        const val KEY_VERSION_NAME = "version_name"
        const val KEY_VERSION_CODE = "version_code"
        const val KEY_TAG = "tag"
        const val KEY_APK_NAME = "apk_name"
        const val KEY_APK_URL = "apk_url"
        const val KEY_APK_SIZE = "apk_size"
        const val KEY_CHECKSUM_NAME = "checksum_name"
        const val KEY_CHECKSUM_URL = "checksum_url"
        const val KEY_RELEASE_URL = "release_url"
        const val KEY_ERROR = "error"
        const val PROGRESS_BYTES = "progress_bytes"
        const val PROGRESS_PERCENT = "progress_percent"
        private const val DOWNLOAD_BUFFER_BYTES = 64 * 1024
        private const val MAX_UPDATE_BYTES = 512L * 1024L * 1024L
        private const val MAX_RETRIES = 2
        private const val TAG = "UpdateDownload"

        internal var clientFactory: ((Context) -> GitHubReleasesClient)? = null
        internal var verifierFactory: ((Context) -> ApkSignatureVerifier)? = null
        internal var notifierFactory: ((Context) -> UpdateNotifier)? = null
        internal var settingsStoreFactory: ((Context) -> SettingsStore)? = null

        internal fun parseSha256Checksum(text: String): String? {
            val firstLine = text.lineSequence().firstOrNull { it.isNotBlank() }?.trim() ?: return null
            val candidate = firstLine.substringBeforeWhitespace()
            return candidate.takeIf { it.matches(Regex("[0-9a-fA-F]{64}")) }
        }

        private fun String.substringBeforeWhitespace(): String {
            val end = indexOfFirst { it.isWhitespace() }
            return if (end < 0) this else substring(0, end)
        }
    }
}
