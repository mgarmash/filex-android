package io.github.mgarmash.filex.work

import android.app.Application
import android.app.Notification
import android.app.NotificationManager
import android.content.Context
import androidx.room.Room
import androidx.work.testing.TestListenableWorkerBuilder
import androidx.work.workDataOf
import io.github.mgarmash.filex.api.FilexClient
import io.github.mgarmash.filex.data.db.FilexDatabase
import io.github.mgarmash.filex.data.db.NotifStateRow
import io.github.mgarmash.filex.data.repo.NotificationRepository
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import io.github.mgarmash.filex.notify.FilexNotifier
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class NotificationPollWorkerTest {
    private lateinit var context: Context
    private lateinit var server: MockWebServer
    private lateinit var database: FilexDatabase
    private lateinit var repository: NotificationRepository
    private lateinit var notifier: FilexNotifier

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        server = MockWebServer()
        server.start()
        database = Room.inMemoryDatabaseBuilder(context, FilexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        insertLegacyAccountPlaceholder(database)
        val settingsStore = SettingsStore(context)
        repository = NotificationRepository(
            notifStateDaoProvider = { database.notifStateDao() },
            shownNotificationDaoProvider = { database.shownNotificationDao() },
            settingsStore = settingsStore,
            apiProvider = { client() },
        )
        notifier = FilexNotifier(context, notificationsEnabled = { true })
        NotificationPollWorker.testRepository = repository
        NotificationPollWorker.testNotifier = notifier
    }

    @After
    fun tearDown() {
        NotificationPollWorker.testRepository = null
        NotificationPollWorker.testNotifier = null
        database.close()
        server.shutdown()
    }

    @Test
    fun workerPostsExpectedNotifications() = runTest {
        database.notifStateDao().save(NotifStateRow(accountId = LEGACY_ACCOUNT_ID, lastSeenId = 0L, lastPollAt = 0L))
        server.enqueue(
            json(
                page(
                    notification(1, "drop.received", "A file arrived"),
                    notification(2, "comment.added", "New comment"),
                ),
            ),
        )
        val worker = notificationWorker()

        val result = worker.doWork()

        assertEquals(androidx.work.ListenableWorker.Result.Success(), result)
        val shadow = Shadows.shadowOf(notificationManager())
        val first = shadow.getNotification("filex-${LEGACY_ACCOUNT_ID.value}-1", FilexNotifier.NOTIFICATION_ID)
        val second = shadow.getNotification("filex-${LEGACY_ACCOUNT_ID.value}-2", FilexNotifier.NOTIFICATION_ID)
        assertNotNull(first)
        assertNotNull(second)
        assertEquals("A file arrived", first.extras.getString(Notification.EXTRA_TITLE))
        assertEquals("New comment", second.extras.getString(Notification.EXTRA_TITLE))
    }

    @Test
    fun workerPostsOneSummaryPerCategoryWhenMoreThanThreeRowsArrive() = runTest {
        database.notifStateDao().save(NotifStateRow(accountId = LEGACY_ACCOUNT_ID, lastSeenId = 0L, lastPollAt = 0L))
        server.enqueue(
            json(
                page(
                    notification(1, "drop.received", "One"),
                    notification(2, "drop.received", "Two"),
                    notification(3, "drop.received", "Three"),
                    notification(4, "drop.received", "Four"),
                ),
            ),
        )
        val worker = notificationWorker()

        val result = worker.doWork()

        assertEquals(androidx.work.ListenableWorker.Result.Success(), result)
        val shadow = Shadows.shadowOf(notificationManager())
        val summary = shadow.getNotification("filex-summary-${LEGACY_ACCOUNT_ID.value}-incoming-4", FilexNotifier.NOTIFICATION_ID)
        assertNotNull(summary)
        assertEquals("4 new notifications", summary.extras.getString(Notification.EXTRA_TITLE))
        assertEquals(1, shadow.size())
    }

    @Test
    fun missingOrMalformedAccountInputFailsValidation() = runTest {
        val missing = TestListenableWorkerBuilder<NotificationPollWorker>(context).build().doWork()
        val malformed = TestListenableWorkerBuilder<NotificationPollWorker>(context)
            .setInputData(workDataOf(NotificationPollWorker.KEY_ACCOUNT_ID to "not-a-uuid"))
            .build()
            .doWork()

        assertTrue(missing is androidx.work.ListenableWorker.Result.Failure)
        assertTrue(malformed is androidx.work.ListenableWorker.Result.Failure)
    }

    private fun notificationWorker(): NotificationPollWorker =
        TestListenableWorkerBuilder<NotificationPollWorker>(context)
            .setInputData(workDataOf(NotificationPollWorker.KEY_ACCOUNT_ID to LEGACY_ACCOUNT_ID.value))
            .build()

    private fun notificationManager(): NotificationManager =
        context.getSystemService(NotificationManager::class.java)

    private fun client(): FilexClient = FilexClient(
        FilexClient.Config(
            baseUrl = server.url("/").toString(),
            tokenProvider = { "test-token" },
            userAgent = "filex-android-test",
            okHttp = OkHttpClient(),
        ),
    )

    private fun json(body: String): MockResponse =
        MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(body)

    private fun page(vararg items: String): String =
        """{"items":[${items.joinToString(",")}],"total":${items.size},"limit":50,"offset":0}"""

    private fun notification(id: Long, event: String, title: String): String =
        """{"id":$id,"event":"$event","severity":"info","title":"$title","body":"body $id",""" +
            """"target":{"kind":"dir","storage":"docs","path":"inbox"},"opens":true,"created_at":"2026-01-01T00:00:00Z"}"""
}
