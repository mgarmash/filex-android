package io.github.mgarmash.filex.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.mgarmash.filex.FilexApp
import io.github.mgarmash.filex.data.db.PinStatus
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import io.github.mgarmash.filex.sync.RunMode
import kotlinx.coroutines.flow.first

class SyncAllWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as FilexApp).container
        val pins = container.database.pinDao().observeAll().first()
        for (pin in pins) {
            if (pin.status != PinStatus.SYNCING) {
                container.database.pinDao().updateStatus(pin.accountId, pin.id, PinStatus.QUEUED, null)
            }
            container.syncScheduler.enqueuePin(
                pinId = pin.id,
                mode = RunMode.SCHEDULED,
                expedited = false,
            )
        }
        return Result.success()
    }

    companion object {
        const val UNIQUE_WORK_NAME = "sync-all"
    }
}
