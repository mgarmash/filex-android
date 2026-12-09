package io.github.mgarmash.filex.ui.offline

import android.os.Looper
import android.util.Log
import androidx.room.Room
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import io.github.mgarmash.filex.data.db.FilexDatabase
import io.github.mgarmash.filex.data.db.PinKind
import io.github.mgarmash.filex.data.db.PinRow
import io.github.mgarmash.filex.data.repo.PinRepository
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import io.github.mgarmash.filex.work.SyncPinWorker
import io.github.mgarmash.filex.work.SyncScheduler
import io.github.mgarmash.filex.work.insertLegacyAccountPlaceholder
import java.util.concurrent.Executors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class OfflineViewModelSyncAllTest {
    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun manualSyncAllFansOutToEveryAccountWithoutAGlobalWorkIdentity() = runTest {
        val mainDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(mainDispatcher)
        val context = RuntimeEnvironment.getApplication()
        val config = Configuration.Builder()
            .setMinimumLoggingLevel(Log.DEBUG)
            .setExecutor(SynchronousExecutor())
            .setTaskExecutor(workManagerTaskExecutor)
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        val workManager = WorkManager.getInstance(context)
        val db = Room.inMemoryDatabaseBuilder(context, FilexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            insertLegacyAccountPlaceholder(db)
            val otherAccount = AccountId("00000000-0000-4000-8000-000000000002")
            insertAccount(db, otherAccount)
            val legacyPinId = 7_700_001L
            val otherPinId = 7_700_002L
            db.pinDao().insert(PinRow(id = legacyPinId, accountId = LEGACY_ACCOUNT_ID, remotePath = "Files://same", kind = PinKind.DIR, createdAt = 1L))
            db.pinDao().insert(PinRow(id = otherPinId, accountId = otherAccount, remotePath = "Files://same", kind = PinKind.DIR, createdAt = 1L))
            val scheduler = SyncScheduler(workManager, ioDispatcher = Dispatchers.Unconfined)
            enqueueManualSyncAll(PinRepository(context.filesDir, db), scheduler)
            shadowOf(Looper.getMainLooper()).idle()

            assertSingleActiveAccountWork(workManager, LEGACY_ACCOUNT_ID, legacyPinId)
            assertSingleActiveAccountWork(workManager, otherAccount, otherPinId)
            val legacyGlobal = workManager.getWorkInfosForUniqueWork(SyncScheduler.LEGACY_SYNC_ALL_WORK).get()
            assertTrue(legacyGlobal.isEmpty() || legacyGlobal.all { it.state == WorkInfo.State.CANCELLED })
        } finally {
            db.close()
        }
    }
    @Test
    fun syncNowUsesThePinsOwningAccountRatherThanAnyActiveAccount() = runTest {
        val mainDispatcher = UnconfinedTestDispatcher(testScheduler)
        Dispatchers.setMain(mainDispatcher)
        val context = RuntimeEnvironment.getApplication()
        val config = Configuration.Builder()
            .setMinimumLoggingLevel(Log.DEBUG)
            .setExecutor(SynchronousExecutor())
            .setTaskExecutor(workManagerTaskExecutor)
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        val workManager = WorkManager.getInstance(context)
        val db = Room.inMemoryDatabaseBuilder(context, FilexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            insertLegacyAccountPlaceholder(db)
            val otherAccount = AccountId("00000000-0000-4000-8000-000000000002")
            insertAccount(db, otherAccount)
            val otherPinId = 7_700_102L
            db.pinDao().insert(PinRow(id = otherPinId, accountId = otherAccount, remotePath = "Files://owned", kind = PinKind.DIR, createdAt = 1L))
            val pinRepository = PinRepository(context.filesDir, db, workDispatcher = mainDispatcher)
            val scheduler = SyncScheduler(workManager, ioDispatcher = Dispatchers.IO)
            val viewModel = OfflineViewModel(
                context = context,
                pinRepository = pinRepository,
                syncScheduler = scheduler,
                settingsStore = SettingsStore(context),
                workManager = workManager,
            )

            viewModel.syncNow(db.pinDao().get(otherAccount, otherPinId)!!)
            advanceUntilIdle()
            shadowOf(Looper.getMainLooper()).idle()

            assertSingleActiveAccountWork(workManager, otherAccount, otherPinId)
        } finally {
            db.close()
        }
    }


    private fun assertSingleActiveAccountWork(workManager: WorkManager, accountId: AccountId, pinId: Long) {
        val unique = SyncPinWorker.uniqueName(accountId, pinId)
        val deadline = System.nanoTime() + 5_000_000_000L
        var allInfos = workManager.getWorkInfosForUniqueWork(unique).get()
        var active = allInfos.filter {
            it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.BLOCKED
        }
        while (active.size != 1 && System.nanoTime() < deadline) {
            shadowOf(Looper.getMainLooper()).idle()
            Thread.sleep(10)
            allInfos = workManager.getWorkInfosForUniqueWork(unique).get()
            active = allInfos.filter {
                it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.BLOCKED
            }
        }
        assertEquals(allInfos.toString(), 1, active.size)
        assertTrue(active.single().tags.contains(SyncScheduler.accountTag(accountId)))
    }

    private fun insertAccount(db: FilexDatabase, accountId: AccountId) {
        db.openHelper.writableDatabase.execSQL(
            "INSERT OR IGNORE INTO accounts " +
                "(id, server_url, user_id, email, username, locale, display_name, server_info_json, server_info_fetched_at, created_at, last_used_at) " +
                "VALUES (?, 'https://server.example', 1, '', '', NULL, NULL, NULL, NULL, 0, 0)",
            arrayOf(accountId.value),
        )
    }

    companion object {
        private val workManagerTaskExecutor = Executors.newCachedThreadPool()
    }
}
