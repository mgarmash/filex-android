package io.github.mgarmash.filex.notify

import io.github.mgarmash.filex.api.NotificationTarget
import io.github.mgarmash.filex.data.repo.CategorizedNotification
import io.github.mgarmash.filex.model.AccountId

interface Notifier {
    fun ensureChannels()
    fun notifyBell(items: List<CategorizedNotification>)
    fun notifyTransferFinished(accountId: AccountId, transferId: Long, title: String, body: String, target: NotificationTarget?)
    fun notifyTransferFailed(accountId: AccountId, transferId: Long, title: String, body: String, target: NotificationTarget?)
    fun notifySyncConflict(accountId: AccountId, pinId: Long, title: String, body: String)
    fun notifySyncError(accountId: AccountId, pinId: Long, title: String, body: String)
    fun notifySyncUpdated(accountId: AccountId, pinId: Long, title: String, body: String)
    fun notifyInstantPushReauth(accountId: AccountId)
    fun cancel(tag: String)
}
