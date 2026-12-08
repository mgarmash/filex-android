package io.github.mgarmash.filex.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.mgarmash.filex.FilexApp

/** Executes exactly one transfer row as unique work named `transfer-<id>`. */
class TransferWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getLong(KEY_TRANSFER_ID, -1L)
        if (id < 0) return Result.failure()
        val executor = executorFactory?.invoke(applicationContext)
            ?: (applicationContext as FilexApp).container.newTransferExecutor()
        return executor.execute(id) { foregroundInfo ->
            setForeground(foregroundInfo)
        }
    }

    companion object {
        const val KEY_TRANSFER_ID = "transfer_id"

        /** JVM tests replace the application-container wiring with an in-memory executor. */
        internal var executorFactory: ((Context) -> TransferExecutor)? = null
    }
}
