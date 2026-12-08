package io.github.mgarmash.filex.work

import android.app.Application
import androidx.room.Room
import io.github.mgarmash.filex.api.FilexClient
import io.github.mgarmash.filex.api.NotificationTarget
import io.github.mgarmash.filex.data.db.AccountRow
import io.github.mgarmash.filex.data.db.FilexDatabase
import io.github.mgarmash.filex.data.db.NotifStateRow
import io.github.mgarmash.filex.data.repo.CategorizedNotification
import io.github.mgarmash.filex.data.repo.NotificationRepository
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import io.github.mgarmash.filex.notify.Notifier
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [33], application = Application::class)
class AccountNotificationPollerTest {
    private lateinit var database: FilexDatabase
    private lateinit var serverA: MockWebServer
    private lateinit var serverB: MockWebServer

    @Before
    fun setUp() {
        database = Room.inMemoryDatabaseBuilder(RuntimeEnvironment.getApplication(), FilexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        serverA = MockWebServer().apply { start() }
        serverB = MockWebServer().apply { start() }
    }

    @After
    fun tearDown() {
        database.close()
        serverA.shutdown()
        serverB.shutdown()
    }

    @Test
    fun unauthorizedFirstAccountDoesNotStopSecondAccountFromPosting() = runTest {
        val accountA = LEGACY_ACCOUNT_ID
        val accountB = AccountId("00000000-0000-4000-8000-000000000002")
        database.accountDao().upsert(accountRow(accountA, serverA.url("/").toString(), 1L))
        database.accountDao().upsert(accountRow(accountB, serverB.url("/").toString(), 2L))
        database.notifStateDao().save(NotifStateRow(accountA, lastSeenId = 0L, lastPollAt = 0L))
        database.notifStateDao().save(NotifStateRow(accountB, lastSeenId = 0L, lastPollAt = 0L))
        serverA.enqueue(MockResponse().setResponseCode(401).setBody("""{"error":"unauthorized","message":"bad token"}"""))
        serverB.enqueue(
            MockResponse().setResponseCode(200).setHeader("Content-Type", "application/json").setBody(
                """{"items":[{"id":42,"event":"drop.received","severity":"info","title":"B file","body":"body","target":{"kind":"none"},"opens":false,"created_at":"2026-01-01T00:00:00Z"}],"total":1,"limit":50,"offset":0}""",
            ),
        )
        val apiOrder = mutableListOf<AccountId>()
        val repository = NotificationRepository(
            notifStateDaoProvider = { database.notifStateDao() },
            shownNotificationDaoProvider = { database.shownNotificationDao() },
            settingsStore = SettingsStore(RuntimeEnvironment.getApplication()),
            apiProvider = { accountId ->
                apiOrder += accountId
                client(if (accountId == accountA) serverA else serverB)
            },
        )
        val notifier = RecordingNotifier()
        val poller = AccountNotificationPoller(
            repository = repository,
            accountIdsProvider = { listOf(accountB, accountA) },
            notifier = notifier,
        )

        val result = poller.pollAll()

        assertEquals(listOf(accountA, accountB), apiOrder)
        assertEquals(setOf(accountA), result.unauthorizedAccounts)
        assertTrue(result.offlineAccounts.isEmpty())
        assertEquals(listOf(accountB), result.shown.map { it.accountId })
        assertEquals(listOf(42L), result.shown.map { it.row.id })
        assertEquals(1, notifier.bellItems.size)
        assertEquals(accountB, notifier.bellItems.single().accountId)
    }

    private fun accountRow(accountId: AccountId, serverUrl: String, userId: Long) = AccountRow(
        id = accountId,
        serverUrl = serverUrl,
        userId = userId,
        email = "user$userId@example.com",
        username = "user$userId",
        locale = null,
        displayName = null,
        serverInfoJson = null,
        serverInfoFetchedAt = null,
        createdAt = 1L,
        lastUsedAt = 1L,
    )

    private fun client(server: MockWebServer) = FilexClient(
        FilexClient.Config(
            baseUrl = server.url("/").toString(),
            tokenProvider = { "test-token" },
            userAgent = "filex-android-test",
            okHttp = OkHttpClient(),
        ),
    )

    private class RecordingNotifier : Notifier {
        val bellItems = mutableListOf<CategorizedNotification>()
        override fun ensureChannels() = Unit
        override fun notifyBell(items: List<CategorizedNotification>) {
            bellItems += items
        }
        override fun notifyTransferFinished(accountId: AccountId, transferId: Long, title: String, body: String, target: NotificationTarget?) = Unit
        override fun notifyTransferFailed(accountId: AccountId, transferId: Long, title: String, body: String, target: NotificationTarget?) = Unit
        override fun notifySyncConflict(accountId: AccountId, pinId: Long, title: String, body: String) = Unit
        override fun notifySyncError(accountId: AccountId, pinId: Long, title: String, body: String) = Unit
        override fun notifySyncUpdated(accountId: AccountId, pinId: Long, title: String, body: String) = Unit
        override fun notifyInstantPushReauth(accountId: AccountId) = Unit
        override fun cancel(tag: String) = Unit
    }
}
