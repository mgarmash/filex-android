package io.github.mgarmash.filex.notify

import android.Manifest
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import io.github.mgarmash.filex.MainActivity
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.api.NotificationTarget
import io.github.mgarmash.filex.api.NotificationTargetKind
import io.github.mgarmash.filex.data.repo.CategorizedNotification
import io.github.mgarmash.filex.data.settings.NotificationCategory
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.nav.NotificationDeepLinkRouter

class FilexNotifier(
    private val context: Context,
    private val notificationsEnabled: () -> Boolean = {
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    },
) : Notifier {
    private val notificationManager: NotificationManager
        get() = context.getSystemService(NotificationManager::class.java)

    override fun ensureChannels() {
        createChannel(PROGRESS_CHANNEL, R.string.channel_progress, NotificationManager.IMPORTANCE_LOW)
        createChannel(NotificationCategory.INCOMING_FILES.id, R.string.channel_incoming_files, NotificationManager.IMPORTANCE_DEFAULT)
        createChannel(NotificationCategory.COMMENTS.id, R.string.channel_comments, NotificationManager.IMPORTANCE_DEFAULT)
        createChannel(NotificationCategory.PROBLEMS.id, R.string.channel_problems, NotificationManager.IMPORTANCE_DEFAULT)
        createChannel(NotificationCategory.SHARES.id, R.string.channel_shares, NotificationManager.IMPORTANCE_DEFAULT)
        createChannel(NotificationCategory.MY_FILE_ACTIVITY.id, R.string.channel_my_file_activity, NotificationManager.IMPORTANCE_DEFAULT)
        createChannel(NotificationCategory.SERVER.id, R.string.channel_server, NotificationManager.IMPORTANCE_DEFAULT)
        createChannel(NotificationCategory.SYNC.id, R.string.channel_sync, NotificationManager.IMPORTANCE_DEFAULT)
        createChannel(NotificationCategory.TRANSFERS.id, R.string.channel_transfers, NotificationManager.IMPORTANCE_DEFAULT)
    }

    override fun notifyBell(items: List<CategorizedNotification>) {
        if (items.isEmpty() || !notificationsEnabled()) return
        ensureChannels()
        if (items.size > BATCH_SUMMARY_THRESHOLD) {
            items.groupBy { it.accountId to it.category }.forEach { (key, rows) ->
                postCategorySummary(key.first, key.second, rows)
            }
        } else {
            items.forEach { item -> postBellRow(item) }
        }
    }

    override fun notifyTransferFinished(accountId: AccountId, transferId: Long, title: String, body: String, target: NotificationTarget?) {
        postLocal(
            accountId = accountId,
            channel = NotificationCategory.TRANSFERS.id,
            tag = "transfer-${accountId.value}-$transferId-finished",
            title = title,
            body = body,
            target = target,
        )
    }

    override fun notifyTransferFailed(accountId: AccountId, transferId: Long, title: String, body: String, target: NotificationTarget?) {
        postLocal(
            accountId = accountId,
            channel = NotificationCategory.TRANSFERS.id,
            tag = "transfer-${accountId.value}-$transferId-failed",
            title = title,
            body = body,
            target = target,
        )
    }

    override fun notifySyncConflict(accountId: AccountId, pinId: Long, title: String, body: String) {
        postLocal(
            accountId = accountId,
            channel = NotificationCategory.SYNC.id,
            tag = "sync-${accountId.value}-$pinId-conflict",
            title = title,
            body = body,
            target = null,
            pinId = pinId,
        )
    }

    override fun notifySyncError(accountId: AccountId, pinId: Long, title: String, body: String) {
        postLocal(
            accountId = accountId,
            channel = NotificationCategory.SYNC.id,
            tag = "sync-${accountId.value}-$pinId-error",
            title = title,
            body = body,
            target = null,
            pinId = pinId,
        )
    }

    override fun notifySyncUpdated(accountId: AccountId, pinId: Long, title: String, body: String) {
        postLocal(
            accountId = accountId,
            channel = NotificationCategory.SYNC.id,
            tag = "sync-${accountId.value}-$pinId-updated",
            title = title,
            body = body,
            target = null,
            pinId = pinId,
        )
    }

    override fun notifyInstantPushReauth(accountId: AccountId) {
        if (!notificationsEnabled()) return
        ensureChannels()
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationDeepLinkRouter.EXTRA_OPEN_NOTIFICATION_SETTINGS, true)
            putExtra(NotificationDeepLinkRouter.EXTRA_ACCOUNT_ID, accountId.value)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            pendingIntentRequestCode(accountId, INSTANT_PUSH_REAUTH_REQUEST_CODE.toLong(), null),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val body = context.getString(R.string.instant_push_reauth_notification_body)
        val notification = Notification.Builder(context, NotificationCategory.SERVER.id)
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setAutoCancel(true)
            .setGroup(groupForChannel(NotificationCategory.SERVER.id))
            .setContentTitle(context.getString(R.string.instant_push_reauth_notification_title))
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .setContentIntent(pendingIntent)
            .build()
        notificationManager.notify("$INSTANT_PUSH_REAUTH_TAG-${accountId.value}", NOTIFICATION_ID, notification)
    }

    override fun cancel(tag: String) {
        notificationManager.cancel(tag, NOTIFICATION_ID)
    }

    private fun postBellRow(item: CategorizedNotification) {
        val row = item.row
        val notification = bellBuilder(item.accountId, item.category, row.target, row.id)
            .setContentTitle(row.title)
            .setContentText(row.body)
            .setStyle(Notification.BigTextStyle().bigText(row.body))
            .setWhen(row.createdAt?.toEpochMilli() ?: System.currentTimeMillis())
            .setShowWhen(row.createdAt != null)
            .build()
        notificationManager.notify("filex-${item.accountId.value}-${row.id}", NOTIFICATION_ID, notification)
    }

    private fun postCategorySummary(accountId: AccountId, category: NotificationCategory, rows: List<CategorizedNotification>) {
        if (rows.isEmpty()) return
        val first = rows.first().row
        val count = rows.size
        val style = Notification.InboxStyle()
        rows.take(SUMMARY_LINES).forEach { item ->
            style.addLine(summaryLine(item.row.title, item.row.body))
        }
        val notification = bellBuilder(accountId, category, first.target, first.id)
            .setContentTitle(
                context.resources.getQuantityString(R.plurals.notification_summary_title, count, count),
            )
            .setContentText(first.title)
            .setStyle(style)
            .setWhen(rows.mapNotNull { it.row.createdAt }.maxOrNull()?.toEpochMilli() ?: System.currentTimeMillis())
            .setShowWhen(true)
            .setGroupSummary(true)
            .build()
        val maxId = rows.maxOf { it.row.id }
        notificationManager.notify("filex-summary-${accountId.value}-${category.id}-$maxId", NOTIFICATION_ID, notification)
    }

    private fun postLocal(
        accountId: AccountId,
        channel: String,
        tag: String,
        title: String,
        body: String,
        target: NotificationTarget?,
        pinId: Long = -1L,
    ) {
        if (!notificationsEnabled()) return
        ensureChannels()
        val notification = bellBuilder(accountId = accountId, channel = channel, target = target, notifId = 0L, pinId = pinId)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(Notification.BigTextStyle().bigText(body))
            .build()
        notificationManager.notify(tag, NOTIFICATION_ID, notification)
    }

    private fun bellBuilder(
        accountId: AccountId,
        category: NotificationCategory,
        target: NotificationTarget,
        notifId: Long,
    ): Notification.Builder = bellBuilder(accountId, category.id, target, notifId)

    private fun bellBuilder(
        accountId: AccountId,
        channel: String,
        target: NotificationTarget?,
        notifId: Long,
        pinId: Long = -1L,
    ): Notification.Builder {
        return Notification.Builder(context, channel)
            .setSmallIcon(android.R.drawable.stat_notify_more)
            .setAutoCancel(true)
            .setGroup(groupForChannel(channel))
            .setContentIntent(deepLinkPendingIntent(accountId, target, notifId, pinId))
    }

    private fun deepLinkPendingIntent(accountId: AccountId, target: NotificationTarget?, notifId: Long, pinId: Long = -1L): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(NotificationDeepLinkRouter.EXTRA_ACCOUNT_ID, accountId.value)
            putExtra(NotificationDeepLinkRouter.EXTRA_NOTIFICATION_ID, notifId)
            putExtra(NotificationDeepLinkRouter.EXTRA_TARGET_KIND, targetKindName(target?.kind))
            target?.storage?.let { putExtra(NotificationDeepLinkRouter.EXTRA_TARGET_STORAGE, it) }
            target?.path?.let { putExtra(NotificationDeepLinkRouter.EXTRA_TARGET_PATH, it) }
            target?.id?.let { putExtra(NotificationDeepLinkRouter.EXTRA_TARGET_SHARE, it) }
            if (pinId >= 0) putExtra(NotificationDeepLinkRouter.EXTRA_PIN_ID, pinId)
        }
        return PendingIntent.getActivity(
            context,
            pendingIntentRequestCode(accountId, notifId, target),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
    }

    private fun pendingIntentRequestCode(accountId: AccountId, notifId: Long, target: NotificationTarget?): Int {
        var hash = 17
        hash = 31 * hash + accountId.value.hashCode()
        hash = 31 * hash + notifId.hashCode()
        hash = 31 * hash + (target?.hashCode() ?: 0)
        return hash and Int.MAX_VALUE
    }

    private fun createChannel(id: String, nameRes: Int, importance: Int) {
        val channel = NotificationChannel(id, context.getString(nameRes), importance)
        notificationManager.createNotificationChannel(channel)
    }

    private fun summaryLine(title: String, body: String): String =
        if (body.isBlank()) title else "$title — $body"

    private fun targetKindName(kind: NotificationTargetKind?): String = when (kind) {
        NotificationTargetKind.FILE -> "file"
        NotificationTargetKind.DIR -> "dir"
        NotificationTargetKind.SHARE -> "share"
        NotificationTargetKind.TRASH -> "trash"
        NotificationTargetKind.APP -> "app"
        NotificationTargetKind.NONE, null -> "none"
    }

    private fun groupForChannel(channel: String): String = "filex-$channel"

    companion object {
        const val PROGRESS_CHANNEL = "progress"
        const val NOTIFICATION_ID = 42
        const val BATCH_SUMMARY_THRESHOLD = 3
        const val SUMMARY_LINES = 5
        const val INSTANT_PUSH_REAUTH_TAG = "unifiedpush-reauth"
        const val INSTANT_PUSH_REAUTH_REQUEST_CODE = 1401
    }
}
