package io.github.mgarmash.filex.work

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import io.github.mgarmash.filex.data.repo.TransferScheduler
import java.util.concurrent.TimeUnit

/** WorkManager facade for user transfers and cache maintenance. */
class WorkManagerTransferScheduler(
    context: Context,
) : TransferScheduler {
    private val workManager = WorkManager.getInstance(context.applicationContext)

    override fun enqueueTransfer(id: Long, wifiOnly: Boolean): String {
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
            .build()
        val request = OneTimeWorkRequestBuilder<TransferWorker>()
            .setInputData(workDataOf(TransferWorker.KEY_TRANSFER_ID to id))
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_SECONDS, TimeUnit.SECONDS)
            .addTag(TRANSFER_TAG)
            .build()
        workManager.enqueueUniqueWork(transferWorkName(id), ExistingWorkPolicy.REPLACE, request)
        return request.id.toString()
    }

    override fun cancelTransfer(id: Long) {
        workManager.cancelUniqueWork(transferWorkName(id))
    }

    override fun enqueueCacheSweep() {
        workManager.enqueueUniqueWork(
            CACHE_SWEEP_NOW_WORK,
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<CacheSweepWorker>().build(),
        )
    }

    fun scheduleDailyCacheSweep() {
        workManager.enqueueUniquePeriodicWork(
            CACHE_SWEEP_DAILY_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<CacheSweepWorker>(1, TimeUnit.DAYS).build(),
        )
    }

    companion object {
        const val TRANSFER_TAG = "transfers"
        const val CACHE_SWEEP_NOW_WORK = "cache-sweep-now"
        const val CACHE_SWEEP_DAILY_WORK = "cache-sweep-daily"
        private const val BACKOFF_SECONDS = 30L
        fun transferWorkName(id: Long): String = "transfer-$id"
    }
}
