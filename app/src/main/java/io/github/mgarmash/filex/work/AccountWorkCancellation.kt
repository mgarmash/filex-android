package io.github.mgarmash.filex.work

import androidx.work.WorkManager
import io.github.mgarmash.filex.model.AccountId
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AccountWorkCancellation(
    private val workManager: WorkManager,
    private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
) {
    suspend fun cancel(accountId: AccountId) = withContext(ioDispatcher) {
        workManager.cancelAllWorkByTag(SyncScheduler.accountTag(accountId)).result.get()
    }
}
