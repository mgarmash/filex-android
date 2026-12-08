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
import io.github.mgarmash.filex.data.db.TransferRow
import io.github.mgarmash.filex.files.FileIntents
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
            .addAction(0, context.getString(R.string.cancel), cancelPendingIntent(row.id))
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
        if (!canPostNotifications()) return
        val view = FileIntents.view(context, file, mimeType, edit = false)
        val canOpen = context.packageManager.queryIntentActivities(view, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
        val builder = NotificationCompat.Builder(context, CHANNEL_TRANSFERS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(row.displayName)
            .setContentText(context.getString(if (canOpen) R.string.tap_to_open else R.string.no_app_can_open))
            .setAutoCancel(true)
        if (canOpen) {
            val pending = PendingIntent.getActivity(
                context,
                (row.id xor OPEN_REQUEST_OFFSET).toInt(),
                view,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.setContentIntent(pending)
        }
        runCatching { manager.notify(finishedNotificationId(row.id), builder.build()) }
    }

    @SuppressLint("MissingPermission")
    fun showShareReady(row: TransferRow, file: File, mimeType: String?) {
        if (!canPostNotifications()) return
        val share = FileIntents.share(context, file, mimeType)
        val canShare = context.packageManager.queryIntentActivities(share, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
        val builder = NotificationCompat.Builder(context, CHANNEL_TRANSFERS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(row.displayName)
            .setContentText(context.getString(if (canShare) R.string.tap_to_share else R.string.share_error))
            .setAutoCancel(true)
        if (canShare) {
            val chooser = FileIntents.chooser(share, context.getString(R.string.share_file_chooser_title))
            val pending = PendingIntent.getActivity(
                context,
                (row.id xor OPEN_REQUEST_OFFSET).toInt(),
                chooser,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
            builder.setContentIntent(pending)
        }
        runCatching { manager.notify(finishedNotificationId(row.id), builder.build()) }
    }

    private fun canPostNotifications(): Boolean =
        Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    private fun cancelPendingIntent(id: Long): PendingIntent {
        val intent = Intent(context, TransferCancelReceiver::class.java)
            .setAction(TransferCancelReceiver.ACTION_CANCEL)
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
