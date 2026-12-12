package io.github.mgarmash.filex.update

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.work.Configuration
import androidx.work.NetworkType
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import io.github.mgarmash.filex.data.settings.SettingsStore
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class UpdateCheckSchedulerTest {
    private lateinit var context: Context
    private lateinit var workManager: WorkManager
    private lateinit var settingsStore: SettingsStore

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        val config = Configuration.Builder()
            .setMinimumLoggingLevel(Log.DEBUG)
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        workManager = WorkManager.getInstance(context)
        settingsStore = SettingsStore(context)
        runBlocking { settingsStore.clear() }
    }

    @After
    fun tearDown() {
        runBlocking { settingsStore.clear() }
    }

    @Test
    fun unmeteredPreferenceConstrainsPeriodicCheckUntilAnUnmeteredWindow() = runTest {
        val scheduler = WorkManagerUpdateCheckScheduler(context, settingsStore)

        scheduler.reschedule()

        var infos = workManager.getWorkInfosForUniqueWork(WorkManagerUpdateCheckScheduler.UNIQUE_WORK_NAME).get()
        assertTrue(infos.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING })
        assertTrue(infos.single().tags.contains(WorkManagerUpdateCheckScheduler.networkTag(NetworkType.UNMETERED)))
        assertFalse(infos.single().tags.contains(WorkManagerUpdateCheckScheduler.networkTag(NetworkType.CONNECTED)))

        settingsStore.setUpdateUnmeteredOnly(false)
        scheduler.reschedule()

        infos = workManager.getWorkInfosForUniqueWork(WorkManagerUpdateCheckScheduler.UNIQUE_WORK_NAME).get()
        assertTrue(infos.any { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING })
        assertTrue(infos.single().tags.contains(WorkManagerUpdateCheckScheduler.networkTag(NetworkType.CONNECTED)))
        assertFalse(infos.single().tags.contains(WorkManagerUpdateCheckScheduler.networkTag(NetworkType.UNMETERED)))
    }

    @Test
    fun optingOutCancelsThePeriodicCheck() = runTest {
        val scheduler = WorkManagerUpdateCheckScheduler(context, settingsStore)
        scheduler.reschedule()
        assertTrue(activeWork().isNotEmpty())

        settingsStore.setUpdateBackgroundChecksEnabled(false)
        scheduler.reschedule()

        assertTrue(activeWork().isEmpty())
    }

    private fun activeWork(): List<WorkInfo> =
        workManager.getWorkInfosForUniqueWork(WorkManagerUpdateCheckScheduler.UNIQUE_WORK_NAME).get()
            .filter { it.state == WorkInfo.State.ENQUEUED || it.state == WorkInfo.State.RUNNING || it.state == WorkInfo.State.BLOCKED }
}
