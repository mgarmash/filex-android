package io.github.mgarmash.filex.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.mgarmash.filex.FilexApp
import io.github.mgarmash.filex.model.AccountId

/** Executes exactly one transfer row as unique work named `transfer-<accountId>-<id>`. */
class TransferWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val id = inputData.getLong(KEY_TRANSFER_ID, -1L)
        val accountId = inputData.getString(KEY_ACCOUNT_ID)?.let(::AccountId)
        if (id < 0 || accountId == null) return Result.failure()
        val executor = executorFactory?.invoke(applicationContext)
            ?: (applicationContext as FilexApp).container.newTransferExecutor()
        return executor.execute(accountId, id) { foregroundInfo ->
            setForeground(foregroundInfo)
        }
    }

    companion object {
        const val KEY_ACCOUNT_ID = "account_id"
        const val KEY_TRANSFER_ID = "transfer_id"

        /** JVM tests replace the application-container wiring with an in-memory executor. */
        internal var executorFactory: ((Context) -> TransferExecutor)? = null
    }
}
