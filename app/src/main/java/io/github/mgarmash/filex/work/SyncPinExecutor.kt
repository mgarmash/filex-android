package io.github.mgarmash.filex.work

import android.app.Notification
import android.content.Context
import android.content.pm.ServiceInfo
import android.os.Build
import android.text.format.Formatter
import androidx.work.Data
import androidx.work.ForegroundInfo
import androidx.work.ListenableWorker.Result
import androidx.work.workDataOf
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.data.db.FilexDatabase
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.data.syncstore.SyncRunner
import io.github.mgarmash.filex.notify.FilexNotifier
import io.github.mgarmash.filex.notify.Notifier
import io.github.mgarmash.filex.provider.PinsDocumentsProvider
import io.github.mgarmash.filex.sync.AuthFailure
import io.github.mgarmash.filex.sync.RunMode
import io.github.mgarmash.filex.sync.RunStatus
import io.github.mgarmash.filex.sync.SyncIssue
import io.github.mgarmash.filex.sync.SyncIssueKind
import io.github.mgarmash.filex.sync.SyncListener
import io.github.mgarmash.filex.sync.SyncPhase
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.runBlocking

class SyncPinExecutor(
    private val context: Context,
    private val database: FilexDatabase,
    private val notifier: Notifier,
    private val runnerFactory: suspend (AccountId, SyncListener) -> SyncRunner?,
    private val onUnauthorized: (AccountId) -> Unit,
    private val syncUpdateNotificationsEnabled: suspend () -> Boolean = { false },
) {
    suspend fun execute(
        accountId: AccountId,
        pinId: Long,
        mode: RunMode,
        setForeground: suspend (ForegroundInfo) -> Unit,
        setProgress: (Data) -> Unit,
    ): Result {
        val pin = database.pinDao().getByIdAnyAccount(pinId) ?: return Result.success()
        if (pin.accountId != accountId || !pin.offlineEnabled) return Result.success()
        val pinName = pin.remotePath.substringAfterLast('/').ifEmpty { pin.remotePath.substringBefore(':') }
        var foreground = false
        var latestPhase = SyncPhase.INVENTORY
        var latestDone = 0
        var latestTotal = 0
        var latestBytesDone = 0L
        var latestBytesTotal = 0L

        fun foregroundInfo(): ForegroundInfo {
            val bytesDone = Formatter.formatShortFileSize(context, latestBytesDone)
            val bytesTotal = Formatter.formatShortFileSize(context, latestBytesTotal)
            val text = context.getString(
                R.string.sync_progress_format,
                pinName,
                latestDone,
                latestTotal,
                bytesDone,
                bytesTotal,
            )
            val notification = Notification.Builder(context, FilexNotifier.PROGRESS_CHANNEL)
                .setSmallIcon(android.R.drawable.stat_notify_sync)
                .setContentTitle(context.getString(R.string.syncing_title))
                .setContentText(text)
                .setOngoing(true)
                .setProgress(latestTotal, latestDone, latestTotal == 0)
                .build()
            val id = SYNC_FOREGROUND_ID_BASE + (pinId % 10_000).toInt()
            return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                ForegroundInfo(id, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
            } else {
                ForegroundInfo(id, notification)
            }
        }

        val listener = object : SyncListener {
            override fun onPhase(phase: SyncPhase, done: Int, total: Int, bytesDone: Long, bytesTotal: Long) {
                latestPhase = phase
                latestDone = done
                latestTotal = total
                latestBytesDone = bytesDone
                latestBytesTotal = bytesTotal
                setProgress(
                    workDataOf(
                        SyncPinWorker.KEY_ACCOUNT_ID to pin.accountId.value,
                        SyncPinWorker.KEY_PIN_ID to pinId,
                        PROGRESS_PHASE to phase.name,
                        PROGRESS_DONE to done,
                        PROGRESS_TOTAL to total,
                        PROGRESS_BYTES_DONE to bytesDone,
                        PROGRESS_BYTES_TOTAL to bytesTotal,
                    ),
                )
                if (total > FOREGROUND_ACTION_THRESHOLD || bytesTotal > FOREGROUND_BYTES_THRESHOLD) {
                    runBlocking { setForeground(foregroundInfo()) }
                    foreground = true
                } else if (foreground) {
                    runBlocking { setForeground(foregroundInfo()) }
                }
            }

            override fun onIssue(issue: SyncIssue) = Unit
        }

        return try {
            val runner = runnerFactory(pin.accountId, listener) ?: return Result.failure()
            val result = try {
                runner.run(pin.accountId, pinId, mode)
            } finally {
                PinsDocumentsProvider.notifySyncFinished(context, pin)
            }
            notifyResult(pin.accountId, pinId, pinName, result.status, result.failed, result.conflicts, result.uploaded + result.downloaded, result.issues)
            when (result.status) {
                RunStatus.AUTH_REQUIRED -> {
                    onUnauthorized(pin.accountId)
                    Result.failure()
                }
                RunStatus.ERROR -> Result.retry()
                else -> Result.success()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            if (hasCause<AuthFailure>(error)) {
                onUnauthorized(pin.accountId)
                Result.failure()
            } else {
                Result.retry()
            }
        }
    }

    private suspend fun notifyResult(
        accountId: AccountId,
        pinId: Long,
        pinName: String,
        status: RunStatus,
        failed: Int,
        conflicts: Int,
        updated: Int,
        issues: List<SyncIssue>,
    ) {
        if (conflicts > 0 || issues.any { it.kind == SyncIssueKind.CONFLICT_COPY }) {
            notifier.notifySyncConflict(
                accountId,
                pinId,
                context.getString(R.string.sync_conflict_notification_title, pinName),
                context.getString(R.string.sync_conflict_notification_body, pinName),
            )
        }
        if (failed > 0 || status == RunStatus.ERROR || status == RunStatus.REMOTE_MISSING || status == RunStatus.LOCAL_MISSING) {
            val detail = issues.firstOrNull()?.detail.orEmpty()
            notifier.notifySyncError(
                accountId,
                pinId,
                context.getString(R.string.sync_error_notification_title, pinName),
                if (detail.isBlank()) context.getString(R.string.sync_error_notification_body, pinName) else detail,
            )
        }
        if (updated > 0 && (status == RunStatus.SUCCESS || status == RunStatus.IN_STEP) && syncUpdateNotificationsEnabled()) {
            notifier.notifySyncUpdated(
                accountId,
                pinId,
                context.getString(R.string.sync_updated_notification_title, pinName),
                context.resources.getQuantityString(R.plurals.sync_updated_notification_body, updated, updated, pinName),
            )
        }
    }

    private inline fun <reified T : Throwable> hasCause(error: Throwable): Boolean {
        var current: Throwable? = error
        while (current != null) {
            if (current is T) return true
            current = current.cause
        }
        return false
    }

    companion object {
        const val PROGRESS_PHASE = "phase"
        const val PROGRESS_DONE = "done"
        const val PROGRESS_TOTAL = "total"
        const val PROGRESS_BYTES_DONE = "bytes_done"
        const val PROGRESS_BYTES_TOTAL = "bytes_total"
        private const val FOREGROUND_ACTION_THRESHOLD = 20
        private const val FOREGROUND_BYTES_THRESHOLD = 50L * 1024L * 1024L
        private const val SYNC_FOREGROUND_ID_BASE = 31_000
    }
}
