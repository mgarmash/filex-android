package io.github.mgarmash.filex.work

import io.github.mgarmash.filex.data.db.TransferDao
import io.github.mgarmash.filex.data.db.TransferRow

/** Coalesces byte progress to Room and notifications independently of the wire callbacks. */
class TransferProgressReporter(
    private val dao: TransferDao,
    private val transferId: Long,
    private val row: TransferRow,
    private val onNotification: suspend (Long) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
) {
    private var lastDbAt = 0L
    private var lastNotificationAt = 0L
    private var lastBytes = -1L

    suspend fun report(bytes: Long, force: Boolean = false) {
        if (!force && bytes == lastBytes) return
        val now = clock()
        if (force || now - lastDbAt >= DB_PROGRESS_INTERVAL_MS) {
            dao.updateProgress(row.accountId, transferId, bytes, now)
            lastDbAt = now
        }
        if (force || now - lastNotificationAt >= NOTIFICATION_INTERVAL_MS) {
            onNotification(bytes)
            lastNotificationAt = now
        }
        lastBytes = bytes
    }

    companion object {
        const val DB_PROGRESS_INTERVAL_MS = 250L
        const val NOTIFICATION_INTERVAL_MS = 500L
    }
}
