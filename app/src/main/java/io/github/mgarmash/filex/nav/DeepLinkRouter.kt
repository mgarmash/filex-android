package io.github.mgarmash.filex.nav

import android.content.Intent
import android.net.Uri
import io.github.mgarmash.filex.api.NotificationTarget
import io.github.mgarmash.filex.api.NotificationTargetKind
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import io.github.mgarmash.filex.model.RemotePath

data class PendingNotificationDeepLink(
    val notifId: Long,
    val target: NotificationTarget,
    val accountId: AccountId?,
    val hasAccountId: Boolean,
)

sealed interface NotificationDeepLinkAction {
    data class OpenFolder(
        val path: String,
        val selectedPath: String? = null,
        val trashPath: String? = null,
    ) : NotificationDeepLinkAction

    data class OpenBrowser(val url: String) : NotificationDeepLinkAction
    data object OpenNotifications : NotificationDeepLinkAction
}

class NotificationDeepLinkRouter(
    private val serverUrlProvider: (AccountId?) -> String?,
    private val accountExists: suspend (AccountId) -> Boolean = { false },
) {
    fun parseIntent(intent: Intent): PendingNotificationDeepLink? {
        val kindText = intent.getStringExtra(EXTRA_TARGET_KIND) ?: return null
        val kind = when (kindText) {
            "file" -> NotificationTargetKind.FILE
            "dir" -> NotificationTargetKind.DIR
            "share" -> NotificationTargetKind.SHARE
            "trash" -> NotificationTargetKind.TRASH
            "app" -> NotificationTargetKind.APP
            else -> NotificationTargetKind.NONE
        }
        val hasAccountId = intent.hasExtra(EXTRA_ACCOUNT_ID)
        return PendingNotificationDeepLink(
            notifId = intent.getLongExtra(EXTRA_NOTIFICATION_ID, 0L),
            target = NotificationTarget(
                kind = kind,
                storage = intent.getStringExtra(EXTRA_TARGET_STORAGE),
                path = intent.getStringExtra(EXTRA_TARGET_PATH),
                id = intent.getStringExtra(EXTRA_TARGET_SHARE),
            ),
            accountId = intent.getStringExtra(EXTRA_ACCOUNT_ID)?.let { raw ->
                runCatching { AccountId(raw) }.getOrNull()
            },
            hasAccountId = hasAccountId,
        )
    }

    suspend fun resolveAccountId(link: PendingNotificationDeepLink): AccountId? =
        resolveAccountId(link.accountId, link.hasAccountId)

    suspend fun resolveAccountId(accountId: AccountId?, hasAccountId: Boolean): AccountId? {
        if (hasAccountId) {
            return accountId?.takeIf { accountExists(it) }
        }
        return LEGACY_ACCOUNT_ID.takeIf { accountExists(it) }
    }

    fun actionFor(link: PendingNotificationDeepLink, accountId: AccountId? = link.accountId): NotificationDeepLinkAction =
        actionFor(link.target, accountId)

    fun actionFor(target: NotificationTarget, accountId: AccountId? = null): NotificationDeepLinkAction = when (target.kind) {
        NotificationTargetKind.SHARE -> {
            val token = target.id?.trim().orEmpty()
            val base = serverUrlProvider(accountId)?.trim()?.trimEnd('/')
            if (token.isEmpty() || base.isNullOrEmpty()) {
                NotificationDeepLinkAction.OpenNotifications
            } else {
                NotificationDeepLinkAction.OpenBrowser("$base/s/$token")
            }
        }
        NotificationTargetKind.DIR -> {
            val remote = remoteTarget(target) ?: return NotificationDeepLinkAction.OpenNotifications
            NotificationDeepLinkAction.OpenFolder(path = remote.toString())
        }
        NotificationTargetKind.FILE -> {
            val remote = remoteTarget(target) ?: return NotificationDeepLinkAction.OpenNotifications
            if (remote.isRoot) {
                NotificationDeepLinkAction.OpenFolder(path = remote.toString())
            } else {
                NotificationDeepLinkAction.OpenFolder(
                    path = remote.parent().toString(),
                    selectedPath = remote.toString(),
                )
            }
        }
        NotificationTargetKind.TRASH -> {
            val remote = remoteTarget(target) ?: return NotificationDeepLinkAction.OpenNotifications
            NotificationDeepLinkAction.OpenFolder(
                path = remote.parent().toString(),
                trashPath = remote.toString(),
            )
        }
        NotificationTargetKind.APP,
        NotificationTargetKind.NONE,
        -> NotificationDeepLinkAction.OpenNotifications
    }

    fun trashBrowserUrl(trashPath: String, accountId: AccountId? = null): String? {
        val base = serverUrlProvider(accountId)?.trim()?.trimEnd('/').orEmpty()
        if (base.isEmpty()) return null
        return "$base/drive/explore?select=${Uri.encode(trashPath)}#.trash"
    }

    private fun remoteTarget(target: NotificationTarget): RemotePath? {
        var storage = target.storage?.trim().orEmpty()
        var rel = target.path?.trim().orEmpty().replace('\\', '/')
        val schemeIndex = rel.indexOf("://")
        if (schemeIndex > 0) {
            if (storage.isEmpty()) storage = rel.substring(0, schemeIndex)
            rel = rel.substring(schemeIndex + 3)
        }
        rel = rel.trim('/')
        if (storage.isEmpty()) return null
        return runCatching { RemotePath.parse("$storage://$rel") }.getOrNull()
    }

    companion object {
        const val EXTRA_NOTIFICATION_ID = "notif_id"
        const val EXTRA_TARGET_KIND = "nav_target_kind"
        const val EXTRA_TARGET_STORAGE = "nav_storage"
        const val EXTRA_TARGET_PATH = "nav_path"
        const val EXTRA_TARGET_SHARE = "nav_share"
        const val EXTRA_OPEN_NOTIFICATION_SETTINGS = "nav_open_notification_settings"
        const val EXTRA_OPEN_UPDATE_SETTINGS = "nav_open_update_settings"
        const val EXTRA_PIN_ID = "nav_pin_id"
        const val EXTRA_ACCOUNT_ID = "nav_account_id"
    }
}
