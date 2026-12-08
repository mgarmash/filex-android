package io.github.mgarmash.filex.work

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import io.github.mgarmash.filex.FilexApp
import io.github.mgarmash.filex.api.UnauthorizedException
import io.github.mgarmash.filex.data.repo.NotificationRepository
import io.github.mgarmash.filex.notify.Notifier
import io.github.mgarmash.filex.model.AccountId
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first

class NotificationPollWorker(
    appContext: Context,
    params: WorkerParameters,
) : CoroutineWorker(appContext, params) {
    private var repositoryOverride: NotificationRepository? = null
    private var notifierOverride: Notifier? = null

    internal constructor(
        appContext: Context,
        params: WorkerParameters,
        repository: NotificationRepository,
        notifier: Notifier,
    ) : this(appContext, params) {
        repositoryOverride = repository
        notifierOverride = notifier
    }

    override suspend fun doWork(): Result {
        val container = (applicationContext as? FilexApp)?.container
        val repository = repositoryOverride ?: testRepository ?: container?.notificationRepository ?: return Result.success()
        val notifier = notifierOverride ?: testNotifier ?: container?.notifier ?: return Result.success()
        return try {
            notifier.ensureChannels()
            val accounts = testAccountIds ?: container?.accountRepository?.observeAccounts()?.first().orEmpty().map { it.id }
            val rows = mutableListOf<io.github.mgarmash.filex.data.repo.CategorizedNotification>()
            var retryNeeded = false
            for (accountId in accounts) {
                try {
                    rows += repository.poll(accountId)
                } catch (error: CancellationException) {
                    throw error
                } catch (error: UnauthorizedException) {
                    // The owning connection already attributed the 401; other accounts still poll.
                } catch (error: IOException) {
                    retryNeeded = true
                }
            }
            if (rows.isNotEmpty()) notifier.notifyBell(rows)
            if (retryNeeded && runAttemptCount < MAX_RETRIES) Result.retry() else Result.success()
        } catch (error: CancellationException) {
            throw error
        }
    }

    companion object {
        const val UNIQUE_PERIODIC_WORK = "notif-poll"
        const val UNIQUE_NOW_WORK = "notif-now"
        const val MAX_RETRIES = 3

        internal var testRepository: NotificationRepository? = null
        internal var testNotifier: Notifier? = null
        internal var testAccountIds: List<AccountId>? = null

        fun enqueuePeriodic(workManager: WorkManager) {
            val request = PeriodicWorkRequestBuilder<NotificationPollWorker>(15, TimeUnit.MINUTES)
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .build()
            workManager.enqueueUniquePeriodicWork(
                UNIQUE_PERIODIC_WORK,
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun enqueueNow(workManager: WorkManager) {
            val request = OneTimeWorkRequestBuilder<NotificationPollWorker>()
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            workManager.enqueueUniqueWork(
                UNIQUE_NOW_WORK,
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }
}
