package io.github.mgarmash.filex.notify

import io.github.mgarmash.filex.api.NotificationTarget
import io.github.mgarmash.filex.data.repo.CategorizedNotification

interface Notifier {
    fun ensureChannels()
    fun notifyBell(items: List<CategorizedNotification>)
    fun notifyTransferFinished(transferId: Long, title: String, body: String, target: NotificationTarget?)
    fun notifyTransferFailed(transferId: Long, title: String, body: String, target: NotificationTarget?)
    fun notifySyncConflict(pinId: Long, title: String, body: String)
    fun notifySyncError(pinId: Long, title: String, body: String)
    fun notifySyncUpdated(pinId: Long, title: String, body: String)
    fun notifyInstantPushReauth()
    fun cancel(tag: String)
}
