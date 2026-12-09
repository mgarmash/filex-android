package io.github.mgarmash.filex.work

import android.content.Context
import android.util.Log
import androidx.room.Room
import androidx.work.Configuration
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import io.github.mgarmash.filex.data.db.FilexDatabase
import io.github.mgarmash.filex.data.db.PinKind
import io.github.mgarmash.filex.data.db.PinRow
import io.github.mgarmash.filex.data.db.PinStatus
import io.github.mgarmash.filex.data.db.TransferDirection
import io.github.mgarmash.filex.data.db.TransferPurpose
import io.github.mgarmash.filex.data.db.TransferRow
import io.github.mgarmash.filex.data.db.TransferState
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class LegacyWorkMigrationTest {
    private lateinit var context: Context
    private lateinit var workManager: WorkManager
    private lateinit var db: FilexDatabase
    private lateinit var settings: SettingsStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        val config = Configuration.Builder()
            .setMinimumLoggingLevel(Log.DEBUG)
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        workManager = WorkManager.getInstance(context)
        db = Room.inMemoryDatabaseBuilder(context, FilexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        insertLegacyAccountPlaceholder(db)
        db.openHelper.writableDatabase.execSQL("UPDATE accounts SET server_url = 'https://legacy.example' WHERE id = '${LEGACY_ACCOUNT_ID.value}'")
        settings = SettingsStore(context)
    }

    @After
    fun tearDown() = kotlinx.coroutines.runBlocking {
        settings.clear()
        db.close()
    }

    @Test
    fun unfinishedLegacyPinAndTransferWorkIsCancelledAndRequeuedOnce() = runTest {
        settings.clear()
        val pinId = db.pinDao().insert(
            PinRow(accountId = LEGACY_ACCOUNT_ID, remotePath = "Files://docs", kind = PinKind.DIR, createdAt = 1L, status = PinStatus.IDLE),
        )
        val queuedTransferId = insertTransfer(TransferState.QUEUED)
        val finishedTransferId = insertTransfer(TransferState.DONE)
        enqueueLegacyOneTime(LegacyWorkMigration.legacyPinWorkName(pinId))
        enqueueLegacyOneTime(LegacyWorkMigration.legacyTransferWorkName(queuedTransferId))
        enqueueLegacyOneTime(SyncScheduler.LEGACY_SYNC_ALL_WORK)
        val migration = newMigration()

        migration.migrate()

        assertCancelled(LegacyWorkMigration.legacyPinWorkName(pinId))
        assertCancelled(LegacyWorkMigration.legacyTransferWorkName(queuedTransferId))
        assertCancelled(SyncScheduler.LEGACY_SYNC_ALL_WORK)
        assertEquals(PinStatus.QUEUED, db.pinDao().get(LEGACY_ACCOUNT_ID, pinId)?.status)
        val scopedPin = activeWork(SyncPinWorker.uniqueName(LEGACY_ACCOUNT_ID, pinId))
        assertEquals(1, scopedPin.size)
        assertTrue(scopedPin.single().tags.contains(SyncScheduler.accountTag(LEGACY_ACCOUNT_ID)))
        val scopedTransfer = activeWork(WorkManagerTransferScheduler.transferWorkName(LEGACY_ACCOUNT_ID, queuedTransferId))
        assertEquals(1, scopedTransfer.size)
        assertTrue(scopedTransfer.single().tags.contains(WorkManagerTransferScheduler.accountTag(LEGACY_ACCOUNT_ID)))
        assertNotNull(db.transferDao().get(LEGACY_ACCOUNT_ID, queuedTransferId)?.workId)
        assertTrue(activeWork(WorkManagerTransferScheduler.transferWorkName(LEGACY_ACCOUNT_ID, finishedTransferId)).isEmpty())

        settings.clear()
        settings.saveLegacyWorkMigrationPending(setOf(pinId), setOf(queuedTransferId))
        migration.migrate()

        assertEquals(1, activeWork(SyncPinWorker.uniqueName(LEGACY_ACCOUNT_ID, pinId)).size)
        assertEquals(1, activeWork(WorkManagerTransferScheduler.transferWorkName(LEGACY_ACCOUNT_ID, queuedTransferId)).size)
        assertTrue(settings.legacyWorkMigrationJournal.first().completed)
    }


    @Test
    fun pendingLegacyWorkDoesNotRequeueAPlainFavorite() = runTest {
        settings.clear()
        val pinId = db.pinDao().insert(
            PinRow(
                accountId = LEGACY_ACCOUNT_ID,
                remotePath = "Files://bookmark",
                kind = PinKind.DIR,
                offlineEnabled = false,
                createdAt = 1L,
                status = PinStatus.IDLE,
            ),
        )
        settings.saveLegacyWorkMigrationPending(setOf(pinId), emptySet())

        newMigration().migrate()

        assertEquals(PinStatus.IDLE, db.pinDao().get(LEGACY_ACCOUNT_ID, pinId)?.status)
        assertTrue(activeWork(SyncPinWorker.uniqueName(LEGACY_ACCOUNT_ID, pinId)).isEmpty())
    }

    @Test
    fun legacyNotificationWorkIsCancelledAndRequeuedWithAccountIdentity() = runTest {
        settings.clear()
        enqueueLegacyOneTime(NotificationPollWorker.LEGACY_UNIQUE_PERIODIC_WORK)
        enqueueLegacyOneTime(NotificationPollWorker.LEGACY_UNIQUE_NOW_WORK)
        val migration = newMigration()

        migration.migrate()

        assertCancelled(NotificationPollWorker.LEGACY_UNIQUE_PERIODIC_WORK)
        assertCancelled(NotificationPollWorker.LEGACY_UNIQUE_NOW_WORK)
        val periodic = activeWork(NotificationPollWorker.periodicWorkName(LEGACY_ACCOUNT_ID))
        val now = activeWork(NotificationPollWorker.nowWorkName(LEGACY_ACCOUNT_ID))
        assertEquals(1, periodic.size)
        assertEquals(1, now.size)
        assertTrue(periodic.single().tags.contains(NotificationPollWorker.TAG_NOTIF_POLL))
        assertTrue(periodic.single().tags.contains(NotificationPollWorker.accountTag(LEGACY_ACCOUNT_ID)))
        assertTrue(now.single().tags.contains(NotificationPollWorker.accountTag(LEGACY_ACCOUNT_ID)))
    }

    private suspend fun insertTransfer(state: TransferState): Long = db.transferDao().insert(
        TransferRow(
            accountId = LEGACY_ACCOUNT_ID,
            direction = TransferDirection.DOWN,
            remotePath = "Files://docs/file-${System.nanoTime()}.bin",
            localUri = "/tmp/file.bin",
            displayName = "file.bin",
            size = 10L,
            bytesDone = 0L,
            state = state,
            error = null,
            createdAt = 1L,
            updatedAt = 1L,
            workId = null,
            purpose = TransferPurpose.USER,
            mime = null,
            remoteSig = null,
            expect = null,
        ),
    )

    private fun enqueueLegacyOneTime(name: String) {
        val request = OneTimeWorkRequestBuilder<SyncPinWorker>()
            .setInitialDelay(1, TimeUnit.DAYS)
            .build()
        workManager.enqueueUniqueWork(name, ExistingWorkPolicy.KEEP, request).result.get()
    }

    private fun newMigration(): LegacyWorkMigration = LegacyWorkMigration(
        workManager = workManager,
        database = db,
        settingsStore = settings,
        syncScheduler = SyncScheduler(workManager, ioDispatcher = Dispatchers.Unconfined),
        transferScheduler = WorkManagerTransferScheduler(context),
        ioDispatcher = Dispatchers.Unconfined,
    )

    private fun activeWork(name: String): List<WorkInfo> =
        workManager.getWorkInfosForUniqueWork(name).get().filter {
            it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.BLOCKED
        }

    private fun assertCancelled(name: String) {
        val infos = workManager.getWorkInfosForUniqueWork(name).get()
        assertTrue(infos.isNotEmpty())
        assertTrue(infos.all { it.state == WorkInfo.State.CANCELLED })
    }
}
