package io.github.mgarmash.filex.nav

import android.app.Application
import android.content.Intent
import io.github.mgarmash.filex.api.NotificationTarget
import io.github.mgarmash.filex.api.NotificationTargetKind
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class NotificationDeepLinkRouterTest {
    private val router = NotificationDeepLinkRouter(
        serverUrlProvider = { accountId ->
            when (accountId) {
                null, LEGACY_ACCOUNT_ID -> "https://files.example/"
                else -> "https://other.example/"
            }
        },
        accountExists = { it == LEGACY_ACCOUNT_ID || it == OTHER_ACCOUNT_ID },
    )

    @Test
    fun fileTargetOpensParentWithFileSelected() {
        val action = router.actionFor(target(NotificationTargetKind.FILE, "docs", "Documents/a.txt"))

        assertEquals(
            NotificationDeepLinkAction.OpenFolder(
                path = "docs://Documents",
                selectedPath = "docs://Documents/a.txt",
            ),
            action,
        )
    }

    @Test
    fun dirTargetOpensFolder() {
        val action = router.actionFor(target(NotificationTargetKind.DIR, "docs", "Documents/inbox"))

        assertEquals(NotificationDeepLinkAction.OpenFolder(path = "docs://Documents/inbox"), action)
    }

    @Test
    fun trashTargetOpensOriginalParentWithTrashMarker() {
        val action = router.actionFor(target(NotificationTargetKind.TRASH, "docs", "Documents/a.txt"))

        assertEquals(
            NotificationDeepLinkAction.OpenFolder(
                path = "docs://Documents",
                trashPath = "docs://Documents/a.txt",
            ),
            action,
        )
        assertEquals(
            "https://files.example/drive/explore?select=docs%3A%2F%2FDocuments%2Fa.txt#.trash",
            router.trashBrowserUrl("docs://Documents/a.txt"),
        )
    }

    @Test
    fun shareTargetOpensBrowserShareUrl() {
        val action = router.actionFor(
            NotificationTarget(NotificationTargetKind.SHARE, storage = null, path = null, id = "token123"),
        )

        assertEquals(NotificationDeepLinkAction.OpenBrowser("https://files.example/s/token123"), action)
    }

    @Test
    fun appAndNoneTargetsOpenNotifications() {
        assertEquals(
            NotificationDeepLinkAction.OpenNotifications,
            router.actionFor(target(NotificationTargetKind.APP, null, null)),
        )
        assertEquals(
            NotificationDeepLinkAction.OpenNotifications,
            router.actionFor(target(NotificationTargetKind.NONE, null, null)),
        )
    }

    @Test
    fun parsesPendingIntentExtras() {
        val intent = Intent().apply {
            putExtra(NotificationDeepLinkRouter.EXTRA_NOTIFICATION_ID, 42L)
            putExtra(NotificationDeepLinkRouter.EXTRA_TARGET_KIND, "file")
            putExtra(NotificationDeepLinkRouter.EXTRA_TARGET_STORAGE, "docs")
            putExtra(NotificationDeepLinkRouter.EXTRA_TARGET_PATH, "Documents/a.txt")
        }

        val parsed = router.parseIntent(intent)

        assertEquals(42L, parsed?.notifId)
        assertEquals(NotificationTargetKind.FILE, parsed?.target?.kind)
        assertEquals("docs", parsed?.target?.storage)
        assertEquals("Documents/a.txt", parsed?.target?.path)
    }


    @Test
    fun parsesAccountAwarePendingIntentExtras() {
        val intent = Intent().apply {
            putExtra(NotificationDeepLinkRouter.EXTRA_ACCOUNT_ID, OTHER_ACCOUNT_ID.value)
            putExtra(NotificationDeepLinkRouter.EXTRA_NOTIFICATION_ID, 42L)
            putExtra(NotificationDeepLinkRouter.EXTRA_TARGET_KIND, "dir")
            putExtra(NotificationDeepLinkRouter.EXTRA_TARGET_STORAGE, "docs")
            putExtra(NotificationDeepLinkRouter.EXTRA_TARGET_PATH, "inbox")
        }

        val parsed = router.parseIntent(intent)

        assertEquals(OTHER_ACCOUNT_ID, parsed?.accountId)
        assertEquals(true, parsed?.hasAccountId)
    }

    @Test
    fun legacyIntentWithoutAccountFallsBackToMigratedAccount() = runTest {
        val intent = Intent().apply {
            putExtra(NotificationDeepLinkRouter.EXTRA_NOTIFICATION_ID, 42L)
            putExtra(NotificationDeepLinkRouter.EXTRA_TARGET_KIND, "dir")
            putExtra(NotificationDeepLinkRouter.EXTRA_TARGET_STORAGE, "docs")
        }
        val parsed = router.parseIntent(intent)!!

        assertEquals(false, parsed.hasAccountId)
        assertEquals(LEGACY_ACCOUNT_ID, router.resolveAccountId(parsed))
    }

    @Test
    fun unknownOrMalformedAccountDoesNotFallBackToAnotherAccount() = runTest {
        val unknown = AccountId("00000000-0000-4000-8000-000000000099")
        val malformedIntent = Intent().apply {
            putExtra(NotificationDeepLinkRouter.EXTRA_ACCOUNT_ID, "not-a-uuid")
            putExtra(NotificationDeepLinkRouter.EXTRA_TARGET_KIND, "dir")
        }
        val unknownIntent = Intent().apply {
            putExtra(NotificationDeepLinkRouter.EXTRA_ACCOUNT_ID, unknown.value)
            putExtra(NotificationDeepLinkRouter.EXTRA_TARGET_KIND, "dir")
        }

        assertNull(router.resolveAccountId(router.parseIntent(malformedIntent)!!))
        assertNull(router.resolveAccountId(router.parseIntent(unknownIntent)!!))
    }

    @Test
    fun shareTargetUsesOwningAccountServerUrl() {
        val action = router.actionFor(
            NotificationTarget(NotificationTargetKind.SHARE, storage = null, path = null, id = "token123"),
            OTHER_ACCOUNT_ID,
        )

        assertEquals(NotificationDeepLinkAction.OpenBrowser("https://other.example/s/token123"), action)
    }

    companion object {
        val OTHER_ACCOUNT_ID = AccountId("00000000-0000-4000-8000-000000000002")
    }

    private fun target(kind: NotificationTargetKind, storage: String?, path: String?) =
        NotificationTarget(kind = kind, storage = storage, path = path, id = null)
}
