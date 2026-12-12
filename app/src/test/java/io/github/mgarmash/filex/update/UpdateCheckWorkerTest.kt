package io.github.mgarmash.filex.update

import android.app.Application
import android.content.Context
import androidx.work.ListenableWorker
import androidx.work.testing.TestListenableWorkerBuilder
import io.github.mgarmash.filex.data.settings.SettingsStore
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class UpdateCheckWorkerTest {
    private lateinit var context: Context
    private lateinit var settingsStore: SettingsStore
    private lateinit var notifier: RecordingNotifier
    private var selection: UpdateSelection = UpdateSelection.UpToDate

    @Before
    fun setUp() {
        context = RuntimeEnvironment.getApplication()
        settingsStore = SettingsStore(context)
        notifier = RecordingNotifier()
        runBlocking { settingsStore.clear() }
        UpdateCheckWorker.settingsStoreFactory = { settingsStore }
        UpdateCheckWorker.checkerFactory = {
            AppUpdateChecker { _, _ -> selection }
        }
        UpdateCheckWorker.availabilityNotifierFactory = { notifier }
        UpdateCheckWorker.releaseUpdatesSupportedOverride = true
    }

    @After
    fun tearDown() {
        UpdateCheckWorker.checkerFactory = null
        UpdateCheckWorker.settingsStoreFactory = null
        UpdateCheckWorker.availabilityNotifierFactory = null
        UpdateCheckWorker.releaseUpdatesSupportedOverride = null
        runBlocking { settingsStore.clear() }
    }

    @Test
    fun availableUpdateIsPostedOnlyOncePerVersion() = runTest {
        val update = update("0.5.0")
        selection = UpdateSelection.Available(update)

        assertTrue(worker().doWork() is ListenableWorker.Result.Success)
        assertTrue(worker().doWork() is ListenableWorker.Result.Success)

        assertEquals(listOf(update), notifier.shown)
        assertEquals("0.5.0", settingsStore.lastNotifiedUpdateVersion.first())
    }

    @Test
    fun newerVersionIsPostedAgainAndRecorded() = runTest {
        settingsStore.setLastNotifiedUpdateVersion("0.4.9")
        val update = update("0.5.0")
        selection = UpdateSelection.Available(update)

        assertTrue(worker().doWork() is ListenableWorker.Result.Success)

        assertEquals(listOf(update), notifier.shown)
        assertEquals("0.5.0", settingsStore.lastNotifiedUpdateVersion.first())
    }

    @Test
    fun equalOrOlderLastNotifiedVersionIsNotPostedAgain() = runTest {
        settingsStore.setLastNotifiedUpdateVersion("0.5.0")
        selection = UpdateSelection.Available(update("0.5.0"))

        assertTrue(worker().doWork() is ListenableWorker.Result.Success)

        assertTrue(notifier.shown.isEmpty())
        assertEquals("0.5.0", settingsStore.lastNotifiedUpdateVersion.first())
    }

    @Test
    fun optOutSkipsTheCheckAndDoesNotNotify() = runTest {
        settingsStore.setUpdateBackgroundChecksEnabled(false)
        var checkerFactoryCalls = 0
        UpdateCheckWorker.checkerFactory = {
            checkerFactoryCalls += 1
            AppUpdateChecker { _, _ -> UpdateSelection.Available(update("0.5.0")) }
        }

        assertTrue(worker().doWork() is ListenableWorker.Result.Success)

        assertEquals(0, checkerFactoryCalls)
        assertTrue(notifier.shown.isEmpty())
        assertNull(settingsStore.lastNotifiedUpdateVersion.first())
    }

    @Test
    fun versionIsRecordedOnlyWhenTheNotificationIsPosted() = runTest {
        val update = update("0.5.0")
        selection = UpdateSelection.Available(update)
        notifier.posts = false

        assertTrue(worker().doWork() is ListenableWorker.Result.Success)

        assertTrue(notifier.shown.isEmpty())
        assertNull(settingsStore.lastNotifiedUpdateVersion.first())
    }

    private fun worker(): UpdateCheckWorker =
        TestListenableWorkerBuilder<UpdateCheckWorker>(context).build()

    private fun update(version: String): AvailableUpdate {
        val apkName = "filex-$version.apk"
        return AvailableUpdate(
            versionName = version,
            versionCode = 500,
            tag = "v$version",
            apkAsset = ReleaseAsset(1L, apkName, "https://api.github.com/assets/apk", 1000L),
            checksumAsset = ReleaseAsset(2L, "$apkName.sha256", "https://api.github.com/assets/sha", 100L),
            releaseUrl = null,
        )
    }

    private class RecordingNotifier(
        var posts: Boolean = true,
    ) : UpdateAvailabilityNotifier {
        val shown = mutableListOf<AvailableUpdate>()

        override fun showAvailable(update: AvailableUpdate): Boolean {
            if (posts) shown += update
            return posts
        }
    }
}
