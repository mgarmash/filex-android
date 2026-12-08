package io.github.mgarmash.filex.ui.settings

import android.util.Log
import androidx.room.Room
import androidx.work.Configuration
import androidx.work.WorkManager
import androidx.work.testing.SynchronousExecutor
import androidx.work.testing.WorkManagerTestInitHelper
import coil3.ImageLoader
import io.github.mgarmash.filex.data.db.FilexDatabase
import io.github.mgarmash.filex.data.repo.DiagnosticsRepository
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.data.settings.SyncInterval
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import io.github.mgarmash.filex.work.SyncScheduler
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SettingsViewModelTest {
    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun changingSyncSettingsUpdatesDataStoreAndReenqueuesPeriodicWork() = runTest {
        val mainDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(mainDispatcher)
        val context = RuntimeEnvironment.getApplication()
        val config = Configuration.Builder()
            .setMinimumLoggingLevel(Log.DEBUG)
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        val workManager = WorkManager.getInstance(context)
        val settingsStore = SettingsStore(context)
        settingsStore.clear()
        val db = Room.inMemoryDatabaseBuilder(context, FilexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        try {
            val diagnostics = DiagnosticsRepository(
                context = context,
                databaseProvider = { db },
                settingsStore = settingsStore,
                appVersionName = "test",
                appVersionCode = 1,
                buildType = "debug",
            )
            val viewModel = SettingsViewModel(
                settingsStore = settingsStore,
                syncScheduler = SyncScheduler(
                    workManager,
                    accountIdsProvider = { listOf(LEGACY_ACCOUNT_ID) },
                    ioDispatcher = Dispatchers.Unconfined,
                ),
                diagnosticsRepository = diagnostics,
                pinsDirectory = File(context.filesDir, "test-pins"),
                viewCacheDirectory = File(context.cacheDir, "test-open"),
                imageLoader = ImageLoader.Builder(context).build(),
                debugBuild = true,
            )
            advanceUntilIdle()

            viewModel.applySyncInterval(SyncInterval.M15)

            assertEquals(SyncInterval.M15, settingsStore.syncInterval.first())
            val intervalTags = workManager.getWorkInfosForUniqueWork(SyncScheduler.accountWorkName(LEGACY_ACCOUNT_ID)).get()
                .single().tags
            assertTrue(intervalTags.contains(SyncScheduler.TAG_INTERVAL_PREFIX + SyncInterval.M15.name))

            viewModel.applyWifiOnly(true)
            viewModel.applyChargingOnly(true)

            assertEquals(true, settingsStore.wifiOnly.first())
            assertEquals(true, settingsStore.chargingOnly.first())
            val constraintTags = workManager.getWorkInfosForUniqueWork(SyncScheduler.accountWorkName(LEGACY_ACCOUNT_ID)).get()
                .single().tags
            assertTrue(constraintTags.contains(SyncScheduler.TAG_NETWORK_PREFIX + "UNMETERED"))
            assertTrue(constraintTags.contains(SyncScheduler.TAG_CHARGING_PREFIX + true))
        } finally {
            db.close()
            settingsStore.clear()
        }
    }

    @Test
    fun clearViewCacheRemovesCompletedFilesButPreservesActivePartials() = runTest {
        val mainDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(mainDispatcher)
        val context = RuntimeEnvironment.getApplication()
        val config = Configuration.Builder()
            .setMinimumLoggingLevel(Log.DEBUG)
            .setExecutor(SynchronousExecutor())
            .build()
        WorkManagerTestInitHelper.initializeTestWorkManager(context, config)
        val settingsStore = SettingsStore(context)
        settingsStore.clear()
        val db = Room.inMemoryDatabaseBuilder(context, FilexDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        val viewCache = File(context.cacheDir, "test-open-clear-${System.nanoTime()}")
        try {
            val nested = File(viewCache, "nested").apply { mkdirs() }
            val completed = File(nested, "completed.bin").apply { writeBytes(byteArrayOf(1, 2, 3)) }
            File(nested, ".filex-access").writeText("123")
            val partial = File(nested, ".filex-part-9").apply { writeBytes(byteArrayOf(4, 5, 6)) }
            val diagnostics = DiagnosticsRepository(
                context = context,
                databaseProvider = { db },
                settingsStore = settingsStore,
                appVersionName = "test",
                appVersionCode = 1,
                buildType = "debug",
            )
            val viewModel = SettingsViewModel(
                settingsStore = settingsStore,
                syncScheduler = SyncScheduler(WorkManager.getInstance(context), ioDispatcher = Dispatchers.Unconfined),
                diagnosticsRepository = diagnostics,
                pinsDirectory = File(context.filesDir, "test-pins"),
                viewCacheDirectory = viewCache,
                imageLoader = ImageLoader.Builder(context).build(),
                ioDispatcher = Dispatchers.Unconfined,
                debugBuild = true,
            )
            advanceUntilIdle()

            viewModel.clearViewCache()
            advanceUntilIdle()

            assertFalse(completed.exists())
            assertFalse(File(nested, ".filex-access").exists())
            assertTrue(partial.exists())
        } finally {
            viewCache.deleteRecursively()
            db.close()
            settingsStore.clear()
        }
    }
}
