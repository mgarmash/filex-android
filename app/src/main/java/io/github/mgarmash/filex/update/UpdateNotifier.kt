package io.github.mgarmash.filex.update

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
import io.github.mgarmash.filex.MainActivity
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.nav.NotificationDeepLinkRouter
import io.github.mgarmash.filex.notify.TransferNotifier

fun interface UpdateAvailabilityNotifier {
    fun showAvailable(update: AvailableUpdate): Boolean
}

class UpdateNotifier(
    private val context: Context,
) : UpdateAvailabilityNotifier {
    private val manager = NotificationManagerCompat.from(context)

    fun createChannels() {
        if (Build.VERSION.SDK_INT >= 26) {
            val system = context.getSystemService(NotificationManager::class.java)
            system.createNotificationChannel(
                NotificationChannel(CHANNEL_UPDATES, context.getString(R.string.channel_updates), NotificationManager.IMPORTANCE_LOW),
            )
        }
    }

    fun progressNotification(update: AvailableUpdate, bytesDone: Long): Notification {
        val total = update.apkAsset.size
        val percent = if (total > 0) ((bytesDone * 100) / total).coerceIn(0, 100).toInt() else 0
        val text = if (total > 0) {
            context.getString(
                R.string.transfer_progress_bytes,
                Formatter.formatShortFileSize(context, bytesDone),
                Formatter.formatShortFileSize(context, total),
            )
        } else {
            Formatter.formatShortFileSize(context, bytesDone)
        }
        return NotificationCompat.Builder(context, TransferNotifier.CHANNEL_PROGRESS)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(context.getString(R.string.update_downloading_title, update.versionName))
            .setContentText(text)
            .setProgress(100, percent, total <= 0)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .build()
    }

    fun cancelProgress() {
        manager.cancel(PROGRESS_NOTIFICATION_ID)
    }

    @SuppressLint("MissingPermission")
    fun showReady(update: AvailableUpdate) {
        if (!canPostNotifications()) return
        val launch = Intent(context, UpdateInstallActivity::class.java)
        val pending = PendingIntent.getActivity(
            context,
            READY_REQUEST_CODE,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, TransferNotifier.CHANNEL_TRANSFERS)
            .setSmallIcon(android.R.drawable.stat_sys_download_done)
            .setContentTitle(context.getString(R.string.update_ready_title, update.versionName))
            .setContentText(context.getString(R.string.update_ready_body))
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        runCatching { manager.notify(READY_NOTIFICATION_ID, notification) }
    }

    @SuppressLint("MissingPermission")
    override fun showAvailable(update: AvailableUpdate): Boolean {
        if (!canPostNotifications()) return false
        createChannels()
        val launch = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationDeepLinkRouter.EXTRA_OPEN_UPDATE_SETTINGS, true)
        }
        val pending = PendingIntent.getActivity(
            context,
            AVAILABLE_REQUEST_CODE,
            launch,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, CHANNEL_UPDATES)
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setContentTitle(context.getString(R.string.update_available_notification_title, update.versionName))
            .setContentText(context.getString(R.string.update_available_notification_body))
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setAutoCancel(true)
            .setContentIntent(pending)
            .build()
        return runCatching {
            manager.notify(AVAILABLE_NOTIFICATION_ID, notification)
            true
        }.getOrDefault(false)
    }

    private fun canPostNotifications(): Boolean =
        Build.VERSION.SDK_INT < 33 || context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    companion object {
        const val PROGRESS_NOTIFICATION_ID = 190_000
        const val CHANNEL_UPDATES = "updates"
        private const val READY_NOTIFICATION_ID = 190_001
        private const val AVAILABLE_NOTIFICATION_ID = 190_002
        private const val READY_REQUEST_CODE = 19_001
        private const val AVAILABLE_REQUEST_CODE = 19_002
    }
}
