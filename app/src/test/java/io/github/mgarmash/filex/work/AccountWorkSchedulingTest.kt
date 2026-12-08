package io.github.mgarmash.filex.work

import android.util.Log
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class AccountWorkSchedulingTest {
    private lateinit var workManager: WorkManager

    @Before
    fun setUp() {
        val context = RuntimeEnvironment.getApplication()
        val config = Configuration.Builder()
            .setMinimumLoggingLevel(Log.DEBUG)
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        workManager = WorkManager.getInstance(context)
    }

    @Test
    fun workerNamesAreExactAndCannotCollideAcrossAccountsOrLegacyNames() {
        val pinId = 42L
        val transferId = 42L
        val accounts = listOf(LEGACY_ACCOUNT_ID, OTHER_ACCOUNT_ID)

        val names = accounts.flatMap { accountId ->
            listOf(
                SyncScheduler.accountWorkName(accountId),
                SyncPinWorker.uniqueName(accountId, pinId),
                WorkManagerTransferScheduler.transferWorkName(accountId, transferId),
            )
        }

        assertEquals("sync-account-00000000-0000-4000-8000-000000000001", SyncScheduler.accountWorkName(LEGACY_ACCOUNT_ID))
        assertEquals("sync-00000000-0000-4000-8000-000000000001-42", SyncPinWorker.uniqueName(LEGACY_ACCOUNT_ID, pinId))
        assertEquals("transfer-00000000-0000-4000-8000-000000000001-42", WorkManagerTransferScheduler.transferWorkName(LEGACY_ACCOUNT_ID, transferId))
        assertEquals("sync-account-00000000-0000-4000-8000-000000000002", SyncScheduler.accountWorkName(OTHER_ACCOUNT_ID))
        assertEquals("sync-00000000-0000-4000-8000-000000000002-42", SyncPinWorker.uniqueName(OTHER_ACCOUNT_ID, pinId))
        assertEquals("transfer-00000000-0000-4000-8000-000000000002-42", WorkManagerTransferScheduler.transferWorkName(OTHER_ACCOUNT_ID, transferId))
        assertEquals(names.size, names.toSet().size)
        assertFalse(names.contains(SyncScheduler.LEGACY_SYNC_ALL_WORK))
        assertFalse(names.contains(LegacyWorkMigration.legacyPinWorkName(pinId)))
        assertFalse(names.contains(LegacyWorkMigration.legacyTransferWorkName(transferId)))
    }

    @Test
    fun notificationWorkerNamesTagsAndInputAreAccountScoped() = runTest {
        NotificationPollWorker.enqueuePeriodic(workManager, LEGACY_ACCOUNT_ID)
        NotificationPollWorker.enqueueNow(workManager, OTHER_ACCOUNT_ID)

        val periodicName = NotificationPollWorker.periodicWorkName(LEGACY_ACCOUNT_ID)
        val nowName = NotificationPollWorker.nowWorkName(OTHER_ACCOUNT_ID)
        assertEquals("notif-poll-00000000-0000-4000-8000-000000000001", periodicName)
        assertEquals("notif-now-00000000-0000-4000-8000-000000000002", nowName)
        val periodic = workManager.getWorkInfosForUniqueWork(periodicName).get().single()
        val now = workManager.getWorkInfosForUniqueWork(nowName).get().single()
        assertTrue(periodic.tags.contains(NotificationPollWorker.TAG_NOTIF_POLL))
        assertTrue(periodic.tags.contains(NotificationPollWorker.accountTag(LEGACY_ACCOUNT_ID)))
        assertTrue(now.tags.contains(NotificationPollWorker.TAG_NOTIF_POLL))
        assertTrue(now.tags.contains(NotificationPollWorker.accountTag(OTHER_ACCOUNT_ID)))
    }

    @Test
    fun transferKeepSemanticsArePerAccountAndAccountCancellationIsSelective() = runTest {
        val scheduler = WorkManagerTransferScheduler(RuntimeEnvironment.getApplication())
        val transferId = 8_770_001L

        val firstWorkId = scheduler.enqueueTransfer(LEGACY_ACCOUNT_ID, transferId, wifiOnly = false)
        val secondWorkId = scheduler.enqueueTransfer(LEGACY_ACCOUNT_ID, transferId, wifiOnly = false)
        val otherWorkId = scheduler.enqueueTransfer(OTHER_ACCOUNT_ID, transferId, wifiOnly = false)
        assertEquals(firstWorkId, secondWorkId)
        assertNotEquals(firstWorkId, otherWorkId)

        val legacyName = WorkManagerTransferScheduler.transferWorkName(LEGACY_ACCOUNT_ID, transferId)
        val otherName = WorkManagerTransferScheduler.transferWorkName(OTHER_ACCOUNT_ID, transferId)
        assertNotEquals(legacyName, otherName)
        assertEquals(1, activeOrQueued(workManager.getWorkInfosForUniqueWork(legacyName).get()).size)
        assertEquals(1, activeOrQueued(workManager.getWorkInfosForUniqueWork(otherName).get()).size)

        AccountWorkCancellation(workManager).cancel(LEGACY_ACCOUNT_ID)

        assertTrue(workManager.getWorkInfosForUniqueWork(legacyName).get().all { it.state == WorkInfo.State.CANCELLED })
        assertEquals(1, activeOrQueued(workManager.getWorkInfosForUniqueWork(otherName).get()).size)
    }

    private fun activeOrQueued(infos: List<WorkInfo>): List<WorkInfo> = infos.filter {
        it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.BLOCKED
    }

    companion object {
        val OTHER_ACCOUNT_ID = AccountId("00000000-0000-4000-8000-000000000002")
    }
}
