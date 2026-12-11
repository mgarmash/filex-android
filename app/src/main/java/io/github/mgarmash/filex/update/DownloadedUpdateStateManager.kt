package io.github.mgarmash.filex.update

import io.github.mgarmash.filex.data.logging.AppLog
import io.github.mgarmash.filex.data.settings.DownloadedUpdate
import io.github.mgarmash.filex.data.settings.DownloadedUpdateVerificationFailure
import io.github.mgarmash.filex.data.settings.DownloadedUpdateVerificationFailureReason
import io.github.mgarmash.filex.data.settings.SettingsStore
import java.io.File
import kotlinx.coroutines.flow.first

/** Applies the lifecycle of the small downloaded-update state and its large APK artifact. */
class DownloadedUpdateStateManager(
    private val settingsStore: SettingsStore,
    private val apkStorage: UpdateApkStorage,
    private val currentVersionName: String,
    private val currentVersionCode: Int,
    private val appLog: AppLog? = null,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun sweep() {
        runCatching { apkStorage.deleteStalePartials() }
            .onFailure { error -> appLog?.w(TAG, "could not sweep stale update partial files", error) }

        val update = settingsStore.downloadedUpdate.first()
        if (update != null) {
            val apk = File(update.apkPath)
            when {
                !isUpgrade(update.versionName) -> discardAsNoLongerUpgrade(update)
                !apk.isFile -> discardInvalid(
                    update = update,
                    verification = null,
                    fileExists = false,
                    source = "startup-sweep",
                )
                !apkStorage.isManagedUpdateFile(apk) -> discardInvalid(
                    update = update,
                    verification = ApkVerificationResult.UNREADABLE,
                    fileExists = true,
                    source = "startup-sweep",
                )
            }
        }

        val failure = settingsStore.downloadedUpdateVerificationFailure.first()
        if (failure != null && !isUpgrade(failure.versionName)) {
            settingsStore.setDownloadedUpdateVerificationFailure(null)
        }
    }

    suspend fun discardInvalid(
        update: DownloadedUpdate,
        verification: ApkVerificationResult?,
        fileExists: Boolean,
        source: String,
    ) {
        val reason = failureReason(verification, fileExists)
        apkStorage.deleteManagedFile(update.apkPath)
        settingsStore.setDownloadedUpdateState(
            update = null,
            verificationFailure = DownloadedUpdateVerificationFailure(
                versionName = update.versionName,
                reason = reason,
                detectedAt = clock(),
            ),
        )
        if (!fileExists) {
            appLog?.w(TAG, "downloaded update APK is missing; source=$source version=${update.versionName}")
        } else {
            val result = verification ?: ApkVerificationResult.UNREADABLE
            appLog?.w(
                TAG,
                "downloaded update verification failed; source=$source version=${update.versionName} result=$result",
            )
        }
    }

    suspend fun discardAsNoLongerUpgrade(update: DownloadedUpdate) {
        apkStorage.deleteManagedFile(update.apkPath)
        settingsStore.setDownloadedUpdate(null)
        appLog?.i(TAG, "discarded downloaded update because it is no longer an upgrade; version=${update.versionName}")
    }

    fun logInstallVerificationPassed(update: DownloadedUpdate, source: String) {
        appLog?.w(
            TAG,
            "downloaded update verification passed before install; source=$source " +
                "version=${update.versionName} result=${ApkVerificationResult.MATCH}",
        )
    }

    suspend fun clearVerificationFailure() {
        settingsStore.setDownloadedUpdateVerificationFailure(null)
    }

    private fun isUpgrade(versionName: String): Boolean = ReleaseCatalog.isVersionNameUpgrade(
        candidateVersionName = versionName,
        currentVersionName = currentVersionName,
        currentVersionCode = currentVersionCode,
    )

    private fun failureReason(
        verification: ApkVerificationResult?,
        fileExists: Boolean,
    ): DownloadedUpdateVerificationFailureReason = when {
        !fileExists -> DownloadedUpdateVerificationFailureReason.FILE_MISSING
        verification == ApkVerificationResult.PACKAGE_MISMATCH -> DownloadedUpdateVerificationFailureReason.PACKAGE_MISMATCH
        verification == ApkVerificationResult.SIGNATURE_MISMATCH -> DownloadedUpdateVerificationFailureReason.SIGNATURE_MISMATCH
        verification == ApkVerificationResult.VERSION_MISMATCH -> DownloadedUpdateVerificationFailureReason.VERSION_MISMATCH
        else -> DownloadedUpdateVerificationFailureReason.UNREADABLE
    }

    private companion object {
        const val TAG = "UpdateDownload"
    }
}
