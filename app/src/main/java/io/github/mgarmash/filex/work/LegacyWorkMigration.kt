package io.github.mgarmash.filex.work

import androidx.work.WorkInfo
import androidx.work.WorkManager
import io.github.mgarmash.filex.data.db.FilexDatabase
import io.github.mgarmash.filex.data.db.PinStatus
import io.github.mgarmash.filex.data.db.TransferState
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.sync.RunMode
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext

class LegacyWorkMigration(
    private val workManager: WorkManager,
    private val database: FilexDatabase,
    private val settingsStore: SettingsStore,
    private val syncScheduler: SyncScheduler,
    private val transferScheduler: WorkManagerTransferScheduler,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun migrate() = withContext(ioDispatcher) {
        val stored = settingsStore.legacyWorkMigrationJournal.first()
        migrateNotificationWork(stored.notificationsCompleted)
        if (stored.completed) return@withContext

        workManager.cancelUniqueWork(SyncScheduler.LEGACY_SYNC_ALL_WORK).result.get()
        val pins = database.pinDao().observeAll().first()
        val transfers = database.transferDao().observeQueue().first()
        val activeLegacyPins = pins
            .filter { it.offlineEnabled && isActiveUniqueWork(legacyPinWorkName(it.id)) }
            .map { it.id }
            .toSet()
        val unfinishedTransfers = transfers
            .filter { it.state == TransferState.QUEUED || it.state == TransferState.RUNNING }
            .map { it.id }
            .toSet()

        val pendingPins = stored.pinIds + activeLegacyPins
        val pendingTransfers = stored.transferIds + unfinishedTransfers
        settingsStore.saveLegacyWorkMigrationPending(pendingPins, pendingTransfers)

        for (pinId in pendingPins) {
            workManager.cancelUniqueWork(legacyPinWorkName(pinId)).result.get()
            val pin = database.pinDao().getByIdAnyAccount(pinId)
            if (
                pin != null &&
                pin.offlineEnabled &&
                !isActiveUniqueWork(SyncPinWorker.uniqueName(pin.accountId, pin.id))
            ) {
                database.pinDao().updateStatus(pin.accountId, pin.id, PinStatus.QUEUED, null)
                syncScheduler.enqueuePin(
                    accountId = pin.accountId,
                    pinId = pin.id,
                    mode = RunMode.MANUAL,
                    expedited = false,
                )
            }
        }

        val wifiOnly = settingsStore.wifiOnly.first()
        for (transferId in pendingTransfers) {
            workManager.cancelUniqueWork(legacyTransferWorkName(transferId)).result.get()
            val transfer = database.transferDao().getAnyAccount(transferId)
            val unfinished = transfer?.state == TransferState.QUEUED || transfer?.state == TransferState.RUNNING
            if (transfer != null && unfinished && !isActiveUniqueWork(WorkManagerTransferScheduler.transferWorkName(transfer.accountId, transfer.id))) {
                val workId = transferScheduler.enqueueTransfer(transfer.accountId, transfer.id, wifiOnly)
                database.transferDao().attachWork(transfer.accountId, transfer.id, workId, clock())
            }
        }

        for (pin in pins) {
            workManager.cancelUniqueWork(legacyPinWorkName(pin.id)).result.get()
        }
        for (transfer in transfers) {
            workManager.cancelUniqueWork(legacyTransferWorkName(transfer.id)).result.get()
        }
        settingsStore.markLegacyWorkMigrationCompleted()
    }

    private suspend fun migrateNotificationWork(alreadyCompleted: Boolean) {
        if (alreadyCompleted) return
        val legacyNowActive = isActiveUniqueWork(NotificationPollWorker.LEGACY_UNIQUE_NOW_WORK)
        workManager.cancelUniqueWork(NotificationPollWorker.LEGACY_UNIQUE_PERIODIC_WORK).result.get()
        workManager.cancelUniqueWork(NotificationPollWorker.LEGACY_UNIQUE_NOW_WORK).result.get()

        val accountIds = database.accountDao().observeAll().first()
            .filter { it.serverUrl.isNotBlank() }
            .map { it.id }
            .distinct()
        for (accountId in accountIds) {
            NotificationPollWorker.enqueuePeriodic(workManager, accountId)
            if (legacyNowActive) {
                NotificationPollWorker.enqueueNow(workManager, accountId)
            }
        }
        settingsStore.markLegacyNotificationWorkMigrationCompleted()
    }

    private fun isActiveUniqueWork(name: String): Boolean =
        workManager.getWorkInfosForUniqueWork(name).get().any { info ->
            info.state == WorkInfo.State.ENQUEUED || info.state == WorkInfo.State.RUNNING || info.state == WorkInfo.State.BLOCKED
        }

    companion object {
        fun legacyPinWorkName(pinId: Long): String = "sync-$pinId"
        fun legacyTransferWorkName(transferId: Long): String = "transfer-$transferId"
    }
}
