package io.github.mgarmash.filex.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.mgarmash.filex.FilexApp
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.sync.RunMode

/** Runs exactly one pin as unique work named `sync-<accountId>-<pinId>`. */
class SyncPinWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val pinId = inputData.getLong(KEY_PIN_ID, -1L)
        val accountId = inputData.getString(KEY_ACCOUNT_ID)?.let(::AccountId)
        if (pinId < 0 || accountId == null) return Result.failure()
        val mode = runCatching { RunMode.valueOf(inputData.getString(KEY_MODE).orEmpty()) }
            .getOrDefault(RunMode.MANUAL)
        val executor = executorFactory?.invoke(applicationContext)
            ?: (applicationContext as FilexApp).container.newSyncPinExecutor()
        return executor.execute(
            accountId = accountId,
            pinId = pinId,
            mode = mode,
            setForeground = { foregroundInfo -> setForeground(foregroundInfo) },
            setProgress = { data -> setProgressAsync(data) },
        )
    }

    companion object {
        const val KEY_ACCOUNT_ID = "account_id"
        const val KEY_PIN_ID = "pin_id"
        const val KEY_MODE = "mode"

        /** JVM tests replace the application-container wiring with an in-memory executor. */
        internal var executorFactory: ((Context) -> SyncPinExecutor)? = null

        fun uniqueName(accountId: AccountId, pinId: Long): String = "sync-${accountId.value}-$pinId"
    }
}
