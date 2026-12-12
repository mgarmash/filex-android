package io.github.mgarmash.filex.update

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import io.github.mgarmash.filex.BuildConfig
import io.github.mgarmash.filex.FilexApp
import io.github.mgarmash.filex.data.settings.SettingsStore
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

class UpdateCheckWorker(
    context: Context,
    params: WorkerParameters,
) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val container = (applicationContext as? FilexApp)?.container
        val settingsStore = settingsStoreFactory?.invoke(applicationContext)
            ?: container?.settingsStore
            ?: error("Update settings store is unavailable")
        if (!settingsStore.updateBackgroundChecksEnabled.first()) return Result.success()
        val supported = releaseUpdatesSupportedOverride ?: (applicationContext.packageName == RELEASE_APPLICATION_ID)
        if (!supported) return Result.success()
        val checker = checkerFactory?.invoke(applicationContext)
            ?: container?.appUpdateChecker
            ?: error("Update checker is unavailable")
        val notifier = availabilityNotifierFactory?.invoke(applicationContext)
            ?: container?.updateNotifier
            ?: UpdateNotifier(applicationContext)

        return try {
            when (val selection = checker.check(BuildConfig.VERSION_NAME, BuildConfig.VERSION_CODE)) {
                is UpdateSelection.Available -> {
                    val update = selection.update
                    val lastNotified = settingsStore.lastNotifiedUpdateVersion.first()
                    if (
                        BackgroundUpdateNotificationPolicy.shouldNotify(update.versionName, lastNotified) &&
                        notifier.showAvailable(update)
                    ) {
                        settingsStore.setLastNotifiedUpdateVersion(update.versionName)
                    }
                    Result.success()
                }
                UpdateSelection.UpToDate,
                UpdateSelection.NoCompatibleAsset,
                -> Result.success()
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: GitHubApiException) {
            if (error.status >= 500 && runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        } catch (error: IOException) {
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.failure()
        }
    }

    companion object {
        private const val MAX_RETRIES = 2

        internal var checkerFactory: ((Context) -> AppUpdateChecker)? = null
        internal var settingsStoreFactory: ((Context) -> SettingsStore)? = null
        internal var availabilityNotifierFactory: ((Context) -> UpdateAvailabilityNotifier)? = null
        internal var releaseUpdatesSupportedOverride: Boolean? = null
    }
}

internal object BackgroundUpdateNotificationPolicy {
    fun shouldNotify(availableVersionName: String, lastNotifiedVersionName: String?): Boolean {
        val available = SemanticVersion.parse(availableVersionName) ?: return false
        val lastNotified = lastNotifiedVersionName?.let(SemanticVersion::parse) ?: return true
        return available > lastNotified
    }
}
