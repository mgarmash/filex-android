package io.github.mgarmash.filex.ui.settings

import androidx.work.WorkInfo
import io.github.mgarmash.filex.data.settings.DownloadedUpdate
import io.github.mgarmash.filex.data.settings.DownloadedUpdateVerificationFailure
import io.github.mgarmash.filex.data.settings.DownloadedUpdateVerificationFailureReason
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.update.ApkSignatureVerifier
import io.github.mgarmash.filex.update.AppUpdateChecker
import io.github.mgarmash.filex.update.AvailableUpdate
import io.github.mgarmash.filex.update.DownloadedUpdateStateManager
import io.github.mgarmash.filex.update.ReleaseAsset
import io.github.mgarmash.filex.update.UpdateApkStorage
import io.github.mgarmash.filex.update.UpdateCheckScheduler
import io.github.mgarmash.filex.update.UpdateDownloadScheduler
import io.github.mgarmash.filex.update.UpdateSelection
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class UpdateViewModelTest {
    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun automaticCheckIsDeferredOnMeteredConnection() = runTest {
        val mainDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(mainDispatcher)
        val context = RuntimeEnvironment.getApplication()
        val settingsStore = SettingsStore(context)
        settingsStore.clear()
        var checks = 0
        val viewModel = newViewModel(
            settingsStore = settingsStore,
            checker = { _, _ ->
                checks += 1
                UpdateSelection.UpToDate
            },
            metered = true,
        )

        viewModel.checkForUpdatesAutomatically()
        advanceUntilIdle()

        assertEquals(UpdateCheckState.MeteredDeferred, viewModel.uiState.value.checkState)
        assertEquals(0, checks)
        settingsStore.clear()
    }

    @Test
    fun manualCheckMapsAnAvailableStableUpdate() = runTest {
        val mainDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(mainDispatcher)
        val context = RuntimeEnvironment.getApplication()
        val settingsStore = SettingsStore(context)
        settingsStore.clear()
        val update = update("0.4.0")
        val viewModel = newViewModel(
            settingsStore = settingsStore,
            checker = { _, _ -> UpdateSelection.Available(update) },
            metered = true,
        )

        viewModel.checkForUpdates()
        advanceUntilIdle()

        assertEquals(UpdateCheckState.Available(update), viewModel.uiState.value.checkState)
        settingsStore.clear()
    }

    @Test
    fun unsupportedPackageDoesNotQueryGithub() = runTest {
        val mainDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(mainDispatcher)
        val context = RuntimeEnvironment.getApplication()
        val settingsStore = SettingsStore(context)
        settingsStore.clear()
        var checks = 0
        val viewModel = newViewModel(
            settingsStore = settingsStore,
            checker = { _, _ ->
                checks += 1
                UpdateSelection.UpToDate
            },
            releaseUpdatesSupported = false,
        )

        viewModel.checkForUpdatesAutomatically()
        viewModel.checkForUpdates()
        advanceUntilIdle()

        assertEquals(UpdateCheckState.UnsupportedBuild, viewModel.uiState.value.checkState)
        assertEquals(0, checks)
        settingsStore.clear()
    }

    @Test
    fun enqueueUsesUnmeteredPreferenceAndClearsVerificationFailure() = runTest {
        val mainDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(mainDispatcher)
        val context = RuntimeEnvironment.getApplication()
        val settingsStore = SettingsStore(context)
        settingsStore.clear()
        settingsStore.setUpdateUnmeteredOnly(false)
        val scheduler = FakeScheduler()
        val update = update("0.4.0")
        val viewModel = newViewModel(
            settingsStore = settingsStore,
            checker = { _, _ -> UpdateSelection.UpToDate },
            scheduler = scheduler,
        )
        advanceUntilIdle()

        val failure = DownloadedUpdateVerificationFailure(
            versionName = "0.4.0",
            reason = DownloadedUpdateVerificationFailureReason.UNREADABLE,
            detectedAt = 123L,
        )
        settingsStore.setDownloadedUpdateVerificationFailure(failure)
        advanceUntilIdle()
        assertEquals(failure, viewModel.uiState.value.downloadedUpdateVerificationFailure)

        viewModel.enqueueDownload(update)

        assertEquals(update, scheduler.enqueued.single().first)
        assertEquals(false, scheduler.enqueued.single().second)
        assertNull(viewModel.uiState.value.downloadedUpdateVerificationFailure)
        val deadline = System.nanoTime() + 5_000_000_000L
        while (settingsStore.downloadedUpdateVerificationFailure.first() != null && System.nanoTime() < deadline) {
            Thread.sleep(10)
            advanceUntilIdle()
        }
        assertNull(settingsStore.downloadedUpdateVerificationFailure.first())
        settingsStore.clear()
    }

    @Test
    fun failedInstallVerificationLeavesAPersistentReasonSpecificStatus() = runTest {
        val mainDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(mainDispatcher)
        val context = RuntimeEnvironment.getApplication()
        val settingsStore = SettingsStore(context)
        settingsStore.clear()
        val updatesDir = File(context.filesDir, "updates").apply { mkdirs() }
        val apk = File(updatesDir, "filex-0.4.0.apk").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val downloaded = DownloadedUpdate(
            versionName = "0.4.0",
            versionCode = 400,
            tag = "v0.4.0",
            apkPath = apk.absolutePath,
            sha256 = "a".repeat(64),
            size = 3L,
            downloadedAt = 123L,
        )
        settingsStore.setDownloadedUpdate(downloaded)
        val viewModel = newViewModel(
            settingsStore = settingsStore,
            checker = { _, _ -> UpdateSelection.UpToDate },
        )
        advanceUntilIdle()
        assertEquals(downloaded, viewModel.uiState.value.downloadedUpdate)

        viewModel.installDownloadedUpdate()
        val deadline = System.nanoTime() + 5_000_000_000L
        while (
            (
                settingsStore.downloadedUpdate.first() != null ||
                    settingsStore.downloadedUpdateVerificationFailure.first() == null
                ) &&
            System.nanoTime() < deadline
        ) {
            Thread.sleep(10)
            advanceUntilIdle()
        }
        advanceUntilIdle()

        assertNull(settingsStore.downloadedUpdate.first())
        val failure = settingsStore.downloadedUpdateVerificationFailure.first()
        assertNotNull(failure)
        assertEquals("0.4.0", failure!!.versionName)
        assertEquals(DownloadedUpdateVerificationFailureReason.UNREADABLE, failure.reason)
        assertEquals(failure, viewModel.uiState.value.downloadedUpdateVerificationFailure)
        apk.delete()
        settingsStore.clear()
    }


    @Test
    fun backgroundCheckTogglePersistsAndReschedulesPeriodicWork() = runTest {
        val mainDispatcher = StandardTestDispatcher(testScheduler)
        Dispatchers.setMain(mainDispatcher)
        val context = RuntimeEnvironment.getApplication()
        val settingsStore = SettingsStore(context)
        settingsStore.clear()
        val checkScheduler = FakeUpdateCheckScheduler()
        val viewModel = newViewModel(
            settingsStore = settingsStore,
            checker = { _, _ -> UpdateSelection.UpToDate },
            updateCheckScheduler = checkScheduler,
        )
        advanceUntilIdle()
        assertTrue(viewModel.uiState.value.backgroundChecksEnabled)

        viewModel.setBackgroundChecksEnabled(false)
        val deadline = System.nanoTime() + 5_000_000_000L
        while (settingsStore.updateBackgroundChecksEnabled.first() && System.nanoTime() < deadline) {
            Thread.sleep(10)
            advanceUntilIdle()
        }
        advanceUntilIdle()

        assertEquals(false, settingsStore.updateBackgroundChecksEnabled.first())
        assertEquals(false, viewModel.uiState.value.backgroundChecksEnabled)
        assertTrue(checkScheduler.rescheduleCalls > 0)
        settingsStore.clear()
    }

    private fun newViewModel(
        settingsStore: SettingsStore,
        checker: AppUpdateChecker,
        scheduler: FakeScheduler = FakeScheduler(),
        updateCheckScheduler: UpdateCheckScheduler = FakeUpdateCheckScheduler(),
        metered: Boolean = false,
        releaseUpdatesSupported: Boolean = true,
    ): UpdateViewModel {
        val context = RuntimeEnvironment.getApplication()
        return UpdateViewModel(
            settingsStore = settingsStore,
            updateChecker = checker,
            updateDownloadScheduler = scheduler,
            updateCheckScheduler = updateCheckScheduler,
            apkSignatureVerifier = ApkSignatureVerifier(context),
            downloadedUpdateStateManager = DownloadedUpdateStateManager(
                settingsStore = settingsStore,
                apkStorage = UpdateApkStorage(context.filesDir, context.cacheDir),
                currentVersionName = "0.3.0",
                currentVersionCode = 300,
            ),
            currentVersionName = "0.3.0",
            currentVersionCode = 300,
            releaseUpdatesSupported = releaseUpdatesSupported,
            isMeteredConnection = { metered },
            canRequestPackageInstalls = { true },
            ioDispatcher = Dispatchers.Unconfined,
        )
    }

    private fun update(version: String): AvailableUpdate {
        val apkName = "filex-$version.apk"
        return AvailableUpdate(
            versionName = version,
            versionCode = 400,
            tag = "v$version",
            apkAsset = ReleaseAsset(1L, apkName, "https://api.github.com/assets/apk", 1000L),
            checksumAsset = ReleaseAsset(2L, "$apkName.sha256", "https://api.github.com/assets/sha", 100L),
            releaseUrl = null,
        )
    }

    private class FakeUpdateCheckScheduler : UpdateCheckScheduler {
        var rescheduleCalls = 0

        override suspend fun reschedule() {
            rescheduleCalls += 1
        }
    }

    private class FakeScheduler : UpdateDownloadScheduler {
        val enqueued = mutableListOf<Pair<AvailableUpdate, Boolean>>()
        private val infos = MutableStateFlow<List<WorkInfo>>(emptyList())

        override fun enqueue(update: AvailableUpdate, unmeteredOnly: Boolean) {
            enqueued += update to unmeteredOnly
        }

        override fun observeDownloads(): Flow<List<WorkInfo>> = infos
    }
}
