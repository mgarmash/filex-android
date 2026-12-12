package io.github.mgarmash.filex.update

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import io.github.mgarmash.filex.data.settings.SettingsStore
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

interface UpdateCheckScheduler {
    suspend fun reschedule()
}

class WorkManagerUpdateCheckScheduler(
    context: Context,
    private val settingsStore: SettingsStore,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) : UpdateCheckScheduler {
    private val workManager = WorkManager.getInstance(context.applicationContext)

    override suspend fun reschedule() = withContext(ioDispatcher) {
        if (!settingsStore.updateBackgroundChecksEnabled.first()) {
            workManager.cancelUniqueWork(UNIQUE_WORK_NAME).result.get()
            return@withContext
        }
        val unmeteredOnly = settingsStore.updateUnmeteredOnly.first()
        val networkType = if (unmeteredOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(networkType)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<UpdateCheckWorker>(1, TimeUnit.DAYS)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, BACKOFF_MINUTES, TimeUnit.MINUTES)
            .addTag(TAG_UPDATE_CHECK)
            .addTag(networkTag(networkType))
            .build()
        workManager.enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        ).result.get()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "app-update-check"
        const val TAG_UPDATE_CHECK = "app-update-check"
        const val TAG_NETWORK_PREFIX = "app-update-check-network-"
        private const val BACKOFF_MINUTES = 30L

        fun networkTag(networkType: NetworkType): String = TAG_NETWORK_PREFIX + networkType.name
    }
}
