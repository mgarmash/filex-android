package io.github.mgarmash.filex.nav

import android.app.Application
import android.content.Intent
import io.github.mgarmash.filex.api.NotificationTarget
import io.github.mgarmash.filex.api.NotificationTargetKind
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class NotificationDeepLinkRouterTest {
    private val router = NotificationDeepLinkRouter { "https://files.example/" }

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

    private fun target(kind: NotificationTargetKind, storage: String?, path: String?) =
        NotificationTarget(kind = kind, storage = storage, path = path, id = null)
}
