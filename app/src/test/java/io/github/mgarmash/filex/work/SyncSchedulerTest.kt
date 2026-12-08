package io.github.mgarmash.filex.work

import android.util.Log
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import io.github.mgarmash.filex.data.settings.SyncInterval
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import io.github.mgarmash.filex.sync.RunMode
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class SyncSchedulerTest {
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
    fun settingsChangeReenqueuesPerAccountPeriodicSyncWithUpdatedConstraints() = runTest {
        val scheduler = scheduler()

        scheduler.reschedule(SyncInterval.M15, wifiOnly = false, chargingOnly = false)
        scheduler.reschedule(SyncInterval.H6, wifiOnly = true, chargingOnly = true)

        for (accountId in listOf(LEGACY_ACCOUNT_ID, OTHER_ACCOUNT_ID)) {
            val infos = workManager.getWorkInfosForUniqueWork(SyncScheduler.accountWorkName(accountId)).get()
            assertEquals(1, infos.size)
            val work = infos.single()
            assertTrue(work.state == WorkInfo.State.ENQUEUED || work.state == WorkInfo.State.RUNNING)
            assertTrue(work.tags.contains(SyncScheduler.TAG_SYNC_ACCOUNT))
            assertTrue(work.tags.contains(SyncScheduler.accountTag(accountId)))
            assertTrue(work.tags.contains(SyncScheduler.TAG_INTERVAL_PREFIX + SyncInterval.H6.name))
            assertTrue(work.tags.contains(SyncScheduler.TAG_NETWORK_PREFIX + "UNMETERED"))
            assertTrue(work.tags.contains(SyncScheduler.TAG_CHARGING_PREFIX + true))
        }
        val legacy = workManager.getWorkInfosForUniqueWork(SyncScheduler.LEGACY_SYNC_ALL_WORK).get()
        assertTrue(legacy.isEmpty() || legacy.all { it.state == WorkInfo.State.CANCELLED })
    }

    @Test
    fun manualOnlyCancelsEveryPerAccountPeriodicSync() = runTest {
        val scheduler = scheduler()
        scheduler.reschedule(SyncInterval.M30, wifiOnly = false, chargingOnly = false)

        scheduler.reschedule(SyncInterval.MANUAL, wifiOnly = false, chargingOnly = false)

        for (accountId in listOf(LEGACY_ACCOUNT_ID, OTHER_ACCOUNT_ID)) {
            val infos = workManager.getWorkInfosForUniqueWork(SyncScheduler.accountWorkName(accountId)).get()
            assertTrue(infos.isEmpty() || infos.all { it.state == WorkInfo.State.CANCELLED })
        }
    }


    @Test
    fun removedAccountsHaveTheirPeriodicWorkCancelled() = runTest {
        scheduler().reschedule(SyncInterval.M30, wifiOnly = false, chargingOnly = false)

        SyncScheduler(
            workManager,
            accountIdsProvider = { listOf(LEGACY_ACCOUNT_ID) },
        ).reschedule(SyncInterval.M30, wifiOnly = false, chargingOnly = false)

        val legacy = workManager.getWorkInfosForUniqueWork(SyncScheduler.accountWorkName(LEGACY_ACCOUNT_ID)).get()
        val other = workManager.getWorkInfosForUniqueWork(SyncScheduler.accountWorkName(OTHER_ACCOUNT_ID)).get()
        assertTrue(legacy.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING })
        assertTrue(other.isEmpty() || other.all { it.state == WorkInfo.State.CANCELLED })
    }

    @Test
    fun pinKeepSemanticsArePerAccountEvenForTheSameFakePinId() = runTest {
        val scheduler = scheduler()
        val pinId = 9_970_001L

        scheduler.enqueuePin(LEGACY_ACCOUNT_ID, pinId, RunMode.MANUAL)
        scheduler.enqueuePin(LEGACY_ACCOUNT_ID, pinId, RunMode.MANUAL)
        scheduler.enqueuePin(OTHER_ACCOUNT_ID, pinId, RunMode.MANUAL)

        val legacyName = SyncPinWorker.uniqueName(LEGACY_ACCOUNT_ID, pinId)
        val otherName = SyncPinWorker.uniqueName(OTHER_ACCOUNT_ID, pinId)
        assertNotEquals(legacyName, otherName)
        val legacy = workManager.getWorkInfosForUniqueWork(legacyName).get().filter { it.state != WorkInfo.State.CANCELLED }
        val other = workManager.getWorkInfosForUniqueWork(otherName).get().filter { it.state != WorkInfo.State.CANCELLED }
        assertEquals(1, legacy.size)
        assertEquals(1, other.size)
        assertTrue(legacy.single().tags.contains(SyncScheduler.accountTag(LEGACY_ACCOUNT_ID)))
        assertTrue(other.single().tags.contains(SyncScheduler.accountTag(OTHER_ACCOUNT_ID)))
    }

    private fun scheduler(): SyncScheduler = SyncScheduler(
        workManager,
        accountIdsProvider = { listOf(LEGACY_ACCOUNT_ID, OTHER_ACCOUNT_ID) },
    )

    companion object {
        val OTHER_ACCOUNT_ID = AccountId("00000000-0000-4000-8000-000000000002")
    }
}
