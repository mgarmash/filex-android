package io.github.mgarmash.filex.notify

import android.app.Application
import android.app.NotificationManager
import io.github.mgarmash.filex.api.BellNotification
import io.github.mgarmash.filex.api.NotificationTarget
import io.github.mgarmash.filex.api.NotificationTargetKind
import io.github.mgarmash.filex.data.repo.CategorizedNotification
import io.github.mgarmash.filex.data.settings.NotificationCategory
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import io.github.mgarmash.filex.nav.NotificationDeepLinkRouter
import java.time.Instant
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class FilexNotifierAccountIdentityTest {
    @Test
    fun sameServerNotificationIdHasDistinctAccountScopedIdentity() {
        val context = RuntimeEnvironment.getApplication()
        val notifier = FilexNotifier(context, notificationsEnabled = { true })
        val other = AccountId("00000000-0000-4000-8000-000000000002")

        notifier.notifyBell(listOf(item(LEGACY_ACCOUNT_ID), item(other)))

        val manager = shadowOf(context.getSystemService(NotificationManager::class.java))
        val legacyTag = "filex-${LEGACY_ACCOUNT_ID.value}-42"
        val otherTag = "filex-${other.value}-42"
        val legacy = manager.getNotification(legacyTag, FilexNotifier.NOTIFICATION_ID)
        val otherNotification = manager.getNotification(otherTag, FilexNotifier.NOTIFICATION_ID)
        assertNotNull(legacy)
        assertNotNull(otherNotification)
        assertNotEquals(shadowOf(legacy.contentIntent).requestCode, shadowOf(otherNotification.contentIntent).requestCode)

        val legacyIntent = shadowOf(legacy.contentIntent).savedIntent
        val otherIntent = shadowOf(otherNotification.contentIntent).savedIntent
        assertEquals(LEGACY_ACCOUNT_ID.value, legacyIntent.getStringExtra(NotificationDeepLinkRouter.EXTRA_ACCOUNT_ID))
        assertEquals(other.value, otherIntent.getStringExtra(NotificationDeepLinkRouter.EXTRA_ACCOUNT_ID))
    }

    private fun item(accountId: AccountId) = CategorizedNotification(
        accountId = accountId,
        row = BellNotification(
            id = 42L,
            event = "drop.received",
            severity = "info",
            title = "Same bell id",
            body = "account-scoped",
            meta = null,
            target = NotificationTarget(kind = NotificationTargetKind.NONE, storage = null, path = null, id = null),
            opens = false,
            createdAt = Instant.EPOCH,
            readAt = null,
        ),
        category = NotificationCategory.INCOMING_FILES,
    )
}
