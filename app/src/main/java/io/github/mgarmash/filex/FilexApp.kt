package io.github.mgarmash.filex

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.mgarmash.filex.work.NotificationPollWorker
import io.github.mgarmash.filex.work.TransferFileJanitor
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

class FilexApp : Application() {
    lateinit var container: AppContainer
        private set

    private var foregroundNotificationPollJob: Job? = null

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)
        runBlocking { container.accountMigrationManager.migrate() }
        container.notifier.ensureChannels()
        container.transferNotifier.createChannels()
        NotificationPollWorker.enqueuePeriodic(container.workManager)
        NotificationPollWorker.enqueueNow(container.workManager)
        registerActivityLifecycleCallbacks(container.activityVisibilityCallbacks)
        runCatching { container.workManagerScheduler.scheduleDailyCacheSweep() }
        container.applicationScope.launch {
            container.syncScheduler.reschedule(
                interval = container.settingsStore.syncInterval.first(),
                wifiOnly = container.settingsStore.wifiOnly.first(),
                chargingOnly = container.settingsStore.chargingOnly.first(),
            )
        }
        container.applicationScope.launch {
            TransferFileJanitor(cacheDir, container.database).sweep()
        }
        ProcessLifecycleOwner.get().lifecycle.addObserver(object : DefaultLifecycleObserver {
            override fun onStart(owner: LifecycleOwner) {
                if (foregroundNotificationPollJob?.isActive == true) return
                foregroundNotificationPollJob = container.applicationScope.launch {
                    while (true) {
                        pollNotificationsOnce()
                        delay(FOREGROUND_POLL_INTERVAL_MS)
                    }
                }
            }

            override fun onStop(owner: LifecycleOwner) {
                foregroundNotificationPollJob?.cancel()
            }
        })
    }

    private suspend fun pollNotificationsOnce() {
        try {
            val rows = container.accountRepository.observeAccounts().first()
                .flatMap { account -> container.notificationRepository.poll(account.id) }
            if (rows.isNotEmpty()) container.notifier.notifyBell(rows)
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            // The worker retries network failures; the next foreground tick is the fallback.
        }
    }

    private companion object {
        const val FOREGROUND_POLL_INTERVAL_MS = 30_000L
    }
}
