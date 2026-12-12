package io.github.mgarmash.filex.notify

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.Formatter
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.data.db.TransferDirection
import io.github.mgarmash.filex.data.db.TransferPurpose
import io.github.mgarmash.filex.data.db.TransferRow
import io.github.mgarmash.filex.open.FilePreviewSupport
import io.github.mgarmash.filex.open.OpenFileIntents
import io.github.mgarmash.filex.work.OpenFileAction
import io.github.mgarmash.filex.work.OpenFileRequest
import io.github.mgarmash.filex.work.TransferCancelReceiver
import java.io.File

/** Owns transfer notification channels and builds all transfer notifications. */
class TransferNotifier(
    private val context: Context,
) {
    private val manager = NotificationManagerCompat.from(context)

    fun createChannels() {
        if (Build.VERSION.SDK_INT >= 26) {
            val system = context.getSystemService(NotificationManager::class.java)
            system.createNotificationChannel(
                NotificationChannel(CHANNEL_PROGRESS, context.getString(R.string.channel_progress), NotificationManager.IMPORTANCE_LOW),
            )
            system.createNotificationChannel(
                NotificationChannel(CHANNEL_TRANSFERS, context.getString(R.string.channel_transfers), NotificationManager.IMPORTANCE_DEFAULT),
            )
        }
    }

    fun progressNotification(row: TransferRow, bytesDone: Long): Notification {
        val percent = if (row.size > 0) ((bytesDone * 100) / row.size).coerceIn(0, 100).toInt() else 0
        val text = if (row.size > 0) {
            context.getString(
                R.string.transfer_progress_bytes,
                Formatter.formatShortFileSize(context, bytesDone),
                Formatter.formatShortFileSize(context, row.size),
            )
        } else {
            Formatter.formatShortFileSize(context, bytesDone)
        }
        return NotificationCompat.Builder(context, CHANNEL_PROGRESS)
            .setSmallIcon(if (row.direction == TransferDirection.DOWN) android.R.drawable.stat_sys_download else android.R.drawable.stat_sys_upload)
            .setContentTitle(row.displayName)
            .setContentText(text)
            .setProgress(100, percent, row.size <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(0, context.getString(R.string.cancel), cancelPendingIntent(row.accountId, row.id))
            .build()
    }

    @SuppressLint("MissingPermission")
    fun showProgress(row: TransferRow, bytesDone: Long) {
        if (!canPostNotifications()) return
        runCatching { manager.notify(notificationId(row.id), progressNotification(row, bytesDone)) }
    }

    fun cancelProgress(id: Long) {
        manager.cancel(notificationId(id))
    }

    @SuppressLint("MissingPermission")
    fun showFinished(row: TransferRow) {
        if (!canPostNotifications()) return
        val message = when {
            row.error != null -> row.error
            row.direction == TransferDirection.UP -> context.getString(R.string.upload_finished)
            else -> context.getString(R.string.download_finished)
        }
        val notification = NotificationCompat.Builder(context, CHANNEL_TRANSFERS)
            .setSmallIcon(if (row.direction == TransferDirection.DOWN) android.R.drawable.stat_sys_download_done else android.R.drawable.stat_sys_upload_done)
            .setContentTitle(row.displayName)
            .setContentText(message)
            .setAutoCancel(true)
            .build()
        runCatching { manager.notify(finishedNotificationId(row.id), notification) }
    }

    @SuppressLint("MissingPermission")
    fun showOpenReady(row: TransferRow, file: File, mimeType: String?) {
        showActionReady(row, file, mimeType, OpenFileAction.VIEW, R.string.tap_to_open)
    }

    @SuppressLint("MissingPermission")
    fun showShareReady(row: TransferRow, file: File, mimeType: String?) {
        showActionReady(row, file, mimeType, OpenFileAction.SHARE, R.string.tap_to_share)
    }

    @SuppressLint("MissingPermission")
    private fun showActionReady(
        row: TransferRow,
        file: File,
        mimeType: String?,
        action: OpenFileAction,
        textRes: Int,
    ) {
        if (!canPostNotifications()) return
        val forceExternal = row.purpose == TransferPurpose.OPEN_EXTERNAL
        val request = OpenFileRequest(file, mimeType, action, forceExternal = forceExternal)
        val previewable = FilePreviewSupport.useInAppPreview(
            fileName = file.name,
            mimeType = mimeType,
            action = action,
            forceExternal = forceExternal,
        )
        val open = if (previewable) {
            OpenFileIntents.mainActivityIntent(context, request)
        } else {
            OpenFileIntents.activityIntent(context, request)
        }
        val pending = PendingIntent.getActivity(
            context,
            (row.id xor OPEN_REQUEST_OFFSET).toInt(),
            open,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_TRANSFERS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(row.displayName)
            .setContentText(context.getString(textRes))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        runCatching { manager.notify(finishedNotificationId(row.id), notification) }
    }

    private fun canPostNotifications(): Boolean =
        Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun cancelPendingIntent(accountId: io.github.mgarmash.filex.model.AccountId, id: Long): PendingIntent {
        val intent = Intent(context, TransferCancelReceiver::class.java)
            .setAction(TransferCancelReceiver.ACTION_CANCEL)
            .putExtra(TransferCancelReceiver.EXTRA_ACCOUNT_ID, accountId.value)
            .putExtra(TransferCancelReceiver.EXTRA_TRANSFER_ID, id)
        return PendingIntent.getBroadcast(
            context,
            id.toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    companion object {
        const val CHANNEL_PROGRESS = "progress"
        const val CHANNEL_TRANSFERS = "transfers"
        private const val NOTIFICATION_BASE = 20_000
        private const val FINISHED_BASE = 120_000
        private const val OPEN_REQUEST_OFFSET = 100_000L
        fun notificationId(id: Long): Int = NOTIFICATION_BASE + (id % 50_000).toInt()
        fun finishedNotificationId(id: Long): Int = FINISHED_BASE + (id % 50_000).toInt()
    }
}
