package io.github.mgarmash.filex.work

import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import io.github.mgarmash.filex.data.settings.SyncInterval
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class SyncScheduler(
    private val workManager: WorkManager,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun reschedule(
        interval: SyncInterval,
        wifiOnly: Boolean,
        chargingOnly: Boolean,
    ) = withContext(ioDispatcher) {
        if (interval == SyncInterval.MANUAL) {
            workManager.cancelUniqueWork(SyncAllWorker.UNIQUE_WORK_NAME).result.get()
            return@withContext
        }

        val networkType = if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED
        val constraints = Constraints.Builder()
            .setRequiredNetworkType(networkType)
            .setRequiresCharging(chargingOnly)
            .setRequiresBatteryNotLow(true)
            .build()
        val request = PeriodicWorkRequestBuilder<SyncAllWorker>(interval.minutes, TimeUnit.MINUTES)
            .setConstraints(constraints)
            .addTag(TAG_INTERVAL_PREFIX + interval.name)
            .addTag(TAG_NETWORK_PREFIX + networkType.name)
            .addTag(TAG_CHARGING_PREFIX + chargingOnly)
            .build()
        workManager.enqueueUniquePeriodicWork(
            SyncAllWorker.UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.UPDATE,
            request,
        ).result.get()
    }

    companion object {
        const val TAG_INTERVAL_PREFIX = "sync-interval-"
        const val TAG_NETWORK_PREFIX = "sync-network-"
        const val TAG_CHARGING_PREFIX = "sync-charging-"
    }
}

private val SyncInterval.minutes: Long
    get() = when (this) {
        SyncInterval.M15 -> 15L
        SyncInterval.M30 -> 30L
        SyncInterval.H1 -> 60L
        SyncInterval.H6 -> 6L * 60L
        SyncInterval.MANUAL -> error("manual sync has no periodic interval")
    }
