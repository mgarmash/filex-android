package io.github.mgarmash.filex.work

import io.github.mgarmash.filex.data.db.FilexDatabase
import io.github.mgarmash.filex.data.db.TransferState
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Deletes orphaned partial files while never touching bytes referenced by active transfers. */
class TransferFileJanitor(
    private val cacheDir: File,
    private val database: FilexDatabase,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    suspend fun sweep(): Int = withContext(Dispatchers.IO) {
        val cutoff = clock() - STALE_AFTER_MS
        var deleted = 0
        cacheDir.walkBottomUp().forEach { file ->
            if (!file.isFile || !file.name.startsWith(".filex-part-") || file.lastModified() >= cutoff) return@forEach
            val id = file.name.removePrefix(".filex-part-").toLongOrNull()
            val row = id?.let { database.transferDao().get(LEGACY_ACCOUNT_ID, it) }
            val active = row?.state == TransferState.QUEUED || row?.state == TransferState.RUNNING
            if (!active && file.delete()) deleted++
        }
        File(cacheDir, "upload").listFiles()?.forEach { file ->
            if (!file.isFile || file.name.startsWith(".filex-part-")) return@forEach
            val row = file.name.toLongOrNull()?.let { database.transferDao().get(LEGACY_ACCOUNT_ID, it) }
            val retryable = row != null && row.state != TransferState.DONE
            if (!retryable && file.delete()) deleted++
        }
        deleted
    }

    companion object {
        const val STALE_AFTER_MS = 24L * 60L * 60L * 1000L
    }
}
