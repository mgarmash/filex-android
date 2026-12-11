package io.github.mgarmash.filex.update

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.workDataOf
import kotlinx.coroutines.flow.Flow

interface UpdateDownloadScheduler {
    fun enqueue(update: AvailableUpdate, unmeteredOnly: Boolean)
    fun observeDownloads(): Flow<List<WorkInfo>>
}

class WorkManagerUpdateDownloadScheduler(
    context: Context,
) : UpdateDownloadScheduler {
    private val workManager = WorkManager.getInstance(context.applicationContext)

    override fun enqueue(update: AvailableUpdate, unmeteredOnly: Boolean) {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (unmeteredOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<UpdateDownloadWorker>()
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
                    UpdateDownloadWorker.KEY_RELEASE_URL to update.releaseUrl,
                ),
            )
            .setConstraints(constraints)
            .build()
        workManager.enqueueUniqueWork(UNIQUE_WORK_NAME, ExistingWorkPolicy.REPLACE, request)
    }

    override fun observeDownloads() = workManager.getWorkInfosForUniqueWorkFlow(UNIQUE_WORK_NAME)

    companion object {
        const val UNIQUE_WORK_NAME = "app-update-download"
    }
}
