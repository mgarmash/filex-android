package io.github.mgarmash.filex.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.mgarmash.filex.FilexApp
import io.github.mgarmash.filex.data.db.PinStatus
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.sync.RunMode
import kotlinx.coroutines.flow.first

/** Periodic fan-out for exactly one account; there is no durable global sync-all worker. */
class SyncAccountWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val accountId = inputData.getString(KEY_ACCOUNT_ID)
            ?.let { raw -> runCatching { AccountId(raw) }.getOrNull() }
            ?: return Result.failure()
        val container = (applicationContext as FilexApp).container
        if (container.database.accountDao().get(accountId) == null) return Result.success()
        val pins = container.database.pinDao().observeForAccount(accountId).first()
        for (pin in pins.filter { it.offlineEnabled }) {
            if (pin.status != PinStatus.SYNCING) {
                container.database.pinDao().updateStatus(pin.accountId, pin.id, PinStatus.QUEUED, null)
            }
            container.syncScheduler.enqueuePin(
                accountId = pin.accountId,
                pinId = pin.id,
                mode = RunMode.SCHEDULED,
                expedited = false,
            )
        }
        return Result.success()
    }

    companion object {
        const val KEY_ACCOUNT_ID = "account_id"
    }
}
