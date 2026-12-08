package io.github.mgarmash.filex.work

import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import androidx.work.workDataOf
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.data.settings.SyncInterval
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.sync.RunMode
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class SyncScheduler(
    private val workManager: WorkManager,
    private val settingsStore: SettingsStore? = null,
    private val accountIdsProvider: suspend () -> List<AccountId> = { emptyList() },
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun reschedule(
        interval: SyncInterval,
        wifiOnly: Boolean,
        chargingOnly: Boolean,
    ) = withContext(ioDispatcher) {
        workManager.cancelUniqueWork(LEGACY_SYNC_ALL_WORK).result.get()
        val existingAccountWork = workManager.getWorkInfos(
            WorkQuery.Builder.fromTags(listOf(TAG_SYNC_ACCOUNT)).build(),
        ).get()
        val accountIds = accountIdsProvider().distinct()
        val wanted = if (interval == SyncInterval.MANUAL) emptySet() else accountIds.toSet()

        if (interval != SyncInterval.MANUAL) {
            val constraints = constraints(wifiOnly, chargingOnly)
            for (accountId in accountIds) {
                val request = PeriodicWorkRequestBuilder<SyncAccountWorker>(interval.minutes, TimeUnit.MINUTES)
                    .setInputData(workDataOf(SyncAccountWorker.KEY_ACCOUNT_ID to accountId.value))
                    .setConstraints(constraints)
                    .addTag(TAG_SYNC_ACCOUNT)
                    .addTag(accountTag(accountId))
                    .addTag(TAG_INTERVAL_PREFIX + interval.name)
                    .addTag(TAG_NETWORK_PREFIX + constraints.requiredNetworkType.name)
                    .addTag(TAG_CHARGING_PREFIX + chargingOnly)
                    .build()
                workManager.enqueueUniquePeriodicWork(
                    accountWorkName(accountId),
                    ExistingPeriodicWorkPolicy.UPDATE,
                    request,
                ).result.get()
            }
        }

        for (info in existingAccountWork) {
            val owner = info.tags.asSequence()
                .filter { it.startsWith(ACCOUNT_TAG_PREFIX) }
                .map { it.removePrefix(ACCOUNT_TAG_PREFIX) }
                .mapNotNull { raw -> runCatching { AccountId(raw) }.getOrNull() }
                .firstOrNull()
            if (owner == null || owner !in wanted) {
                workManager.cancelWorkById(info.id).result.get()
            }
        }
    }

    suspend fun enqueuePin(
        accountId: AccountId,
        pinId: Long,
        mode: RunMode = RunMode.MANUAL,
        expedited: Boolean = false,
        delayMillis: Long = 0L,
        replaceWhenIdle: Boolean = false,
    ) = withContext(ioDispatcher) {
        val unique = SyncPinWorker.uniqueName(accountId, pinId)
        val active = workManager.getWorkInfosForUniqueWork(unique).get().any {
            it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.BLOCKED
        }
        val policy = if (replaceWhenIdle && !active) ExistingWorkPolicy.REPLACE else ExistingWorkPolicy.KEEP
        if (active && policy == ExistingWorkPolicy.KEEP) return@withContext
        val builder = OneTimeWorkRequestBuilder<SyncPinWorker>()
            .setInputData(workDataOf(SyncPinWorker.KEY_ACCOUNT_ID to accountId.value, SyncPinWorker.KEY_PIN_ID to pinId, SyncPinWorker.KEY_MODE to mode.name))
            .setConstraints(currentConstraints(expedited))
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 1, TimeUnit.MINUTES)
            .addTag(TAG_SYNC_PIN)
            .addTag(accountTag(accountId))
        if (delayMillis > 0) builder.setInitialDelay(delayMillis, TimeUnit.MILLISECONDS)
        if (expedited) builder.setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
        workManager.enqueueUniqueWork(unique, policy, builder.build()).result.get()
    }

    suspend fun cancelPin(accountId: AccountId, pinId: Long) = withContext(ioDispatcher) {
        workManager.cancelUniqueWork(SyncPinWorker.uniqueName(accountId, pinId)).result.get()
    }

    private suspend fun currentConstraints(expedited: Boolean): Constraints {
        val store = settingsStore ?: return Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .apply { if (!expedited) setRequiresBatteryNotLow(true) }
            .build()
        return constraints(store.wifiOnly.first(), store.chargingOnly.first(), includePowerRequirements = !expedited)
    }

    private fun constraints(
        wifiOnly: Boolean,
        chargingOnly: Boolean,
        includePowerRequirements: Boolean = true,
    ): Constraints = Constraints.Builder()
        .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
        .apply {
            if (includePowerRequirements) {
                setRequiresCharging(chargingOnly)
                setRequiresBatteryNotLow(true)
            }
        }
        .build()

    companion object {
        const val TAG_SYNC_PIN = "sync-pin"
        const val TAG_SYNC_ACCOUNT = "sync-account"
        const val TAG_INTERVAL_PREFIX = "sync-interval-"
        const val TAG_NETWORK_PREFIX = "sync-network-"
        const val TAG_CHARGING_PREFIX = "sync-charging-"
        const val LEGACY_SYNC_ALL_WORK = "sync-all"
        private const val ACCOUNT_TAG_PREFIX = "account:"

        fun accountTag(accountId: AccountId): String = ACCOUNT_TAG_PREFIX + accountId.value
        fun accountWorkName(accountId: AccountId): String = "sync-account-${accountId.value}"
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
