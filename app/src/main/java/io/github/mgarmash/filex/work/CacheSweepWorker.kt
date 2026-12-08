package io.github.mgarmash.filex.work

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.mgarmash.filex.FilexApp
import kotlinx.coroutines.flow.first

/** Daily and post-download view-cache eviction. */
class CacheSweepWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as FilexApp).container
        val limit = container.settingsStore.viewCacheLimitBytes.first()
        ViewCacheSweeper(applicationContext.cacheDir).sweep(limit)
        return Result.success()
    }
}
