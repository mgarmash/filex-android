package io.github.mgarmash.filex.ui.settings

import androidx.work.WorkInfo
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.update.ApkSignatureVerifier
import io.github.mgarmash.filex.update.AppUpdateChecker
import io.github.mgarmash.filex.update.AvailableUpdate
import io.github.mgarmash.filex.update.ReleaseAsset
import io.github.mgarmash.filex.update.UpdateDownloadScheduler
import io.github.mgarmash.filex.update.UpdateSelection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.StandardTestDispatcher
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
    fun enqueueUsesUnmeteredPreference() = runTest {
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

        viewModel.enqueueDownload(update)

        assertEquals(update, scheduler.enqueued.single().first)
        assertEquals(false, scheduler.enqueued.single().second)
        settingsStore.clear()
    }

    private fun newViewModel(
        settingsStore: SettingsStore,
        checker: AppUpdateChecker,
        scheduler: FakeScheduler = FakeScheduler(),
        metered: Boolean = false,
        releaseUpdatesSupported: Boolean = true,
    ): UpdateViewModel {
        val context = RuntimeEnvironment.getApplication()
        return UpdateViewModel(
            settingsStore = settingsStore,
            updateChecker = checker,
            updateDownloadScheduler = scheduler,
            apkSignatureVerifier = ApkSignatureVerifier(context),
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

    private class FakeScheduler : UpdateDownloadScheduler {
        val enqueued = mutableListOf<Pair<AvailableUpdate, Boolean>>()
        private val infos = MutableStateFlow<List<WorkInfo>>(emptyList())

        override fun enqueue(update: AvailableUpdate, unmeteredOnly: Boolean) {
            enqueued += update to unmeteredOnly
        }

        override fun observeDownloads(): Flow<List<WorkInfo>> = infos
    }
}
