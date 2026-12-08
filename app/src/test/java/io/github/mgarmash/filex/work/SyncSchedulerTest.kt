package io.github.mgarmash.filex.work

import android.util.Log
import androidx.work.Configuration
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import io.github.mgarmash.filex.data.settings.SyncInterval
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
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
    fun settingsChangeReenqueuesPeriodicSyncWithUpdatedConstraints() = runTest {
        val scheduler = SyncScheduler(workManager)

        scheduler.reschedule(SyncInterval.M15, wifiOnly = false, chargingOnly = false)
        scheduler.reschedule(SyncInterval.H6, wifiOnly = true, chargingOnly = true)

        val infos = workManager.getWorkInfosForUniqueWork(SyncAllWorker.UNIQUE_WORK_NAME).get()
        assertEquals(1, infos.size)
        val work = infos.single()
        assertTrue(work.state == WorkInfo.State.ENQUEUED || work.state == WorkInfo.State.RUNNING)
        assertTrue(work.tags.contains(SyncScheduler.TAG_INTERVAL_PREFIX + SyncInterval.H6.name))
        assertTrue(work.tags.contains(SyncScheduler.TAG_NETWORK_PREFIX + "UNMETERED"))
        assertTrue(work.tags.contains(SyncScheduler.TAG_CHARGING_PREFIX + true))
    }

    @Test
    fun manualOnlyCancelsPeriodicSync() = runTest {
        val scheduler = SyncScheduler(workManager)
        scheduler.reschedule(SyncInterval.M30, wifiOnly = false, chargingOnly = false)

        scheduler.reschedule(SyncInterval.MANUAL, wifiOnly = false, chargingOnly = false)

        val infos = workManager.getWorkInfosForUniqueWork(SyncAllWorker.UNIQUE_WORK_NAME).get()
        assertTrue(infos.isEmpty() || infos.all { it.state == WorkInfo.State.CANCELLED })
    }
}
