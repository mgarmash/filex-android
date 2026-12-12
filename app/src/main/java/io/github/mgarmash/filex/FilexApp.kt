package io.github.mgarmash.filex

import android.app.Application
import androidx.lifecycle.DefaultLifecycleObserver
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.ProcessLifecycleOwner
import io.github.mgarmash.filex.work.AccountNotificationPoller
import io.github.mgarmash.filex.work.NotificationPollWorker
import io.github.mgarmash.filex.work.TransferFileJanitor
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
        runBlocking {
            container.accountMigrationManager.migrate()
            container.legacyWorkMigration.migrate()
        }
        container.notifier.ensureChannels()
        container.transferNotifier.createChannels()
        container.updateNotifier.createChannels()
        container.applicationScope.launch {
            scheduleNotificationPolling()
        }
        registerActivityLifecycleCallbacks(container.activityVisibilityCallbacks)
        runCatching { container.workManagerScheduler.scheduleDailyCacheSweep() }
        container.applicationScope.launch {
            container.rescheduleSync()
        }
        container.applicationScope.launch {
            container.updateCheckScheduler.reschedule()
        }
        container.applicationScope.launch {
            TransferFileJanitor(cacheDir, container.database).sweep()
        }
        container.applicationScope.launch {
            container.downloadedUpdateStateManager.sweep()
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

    private suspend fun scheduleNotificationPolling() {
        val accountIds = container.accountRepository.observeAccounts().first().map { it.id }
        for (accountId in accountIds) {
            NotificationPollWorker.enqueuePeriodic(container.workManager, accountId)
            NotificationPollWorker.enqueueNow(container.workManager, accountId)
        }
    }

    private suspend fun pollNotificationsOnce() {
        AccountNotificationPoller(
            repository = container.notificationRepository,
            accountIdsProvider = {
                container.accountRepository.observeAccounts().first().map { it.id }
            },
            notifier = container.notifier,
        ).pollAll()
    }

    private companion object {
        const val FOREGROUND_POLL_INTERVAL_MS = 30_000L
    }
}
