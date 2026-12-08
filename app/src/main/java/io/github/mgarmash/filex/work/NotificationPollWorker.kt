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
import androidx.work.workDataOf
import io.github.mgarmash.filex.FilexApp
import io.github.mgarmash.filex.api.UnauthorizedException
import io.github.mgarmash.filex.data.repo.NotificationRepository
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.notify.Notifier
import java.io.IOException
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CancellationException

/** Polls the bell of exactly one account as unique work named `notif-poll-<accountId>`. */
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
        val accountId = inputData.getString(KEY_ACCOUNT_ID)
            ?.let { raw -> runCatching { AccountId(raw) }.getOrNull() }
            ?: return Result.failure()
        val container = (applicationContext as? FilexApp)?.container
        if (container != null && container.database.accountDao().get(accountId) == null) {
            return Result.success()
        }
        val repository = repositoryOverride ?: testRepository ?: container?.notificationRepository ?: return Result.success()
        val notifier = notifierOverride ?: testNotifier ?: container?.notifier ?: return Result.success()
        return try {
            notifier.ensureChannels()
            val rows = repository.poll(accountId)
            if (rows.isNotEmpty()) notifier.notifyBell(rows)
            Result.success()
        } catch (error: CancellationException) {
            throw error
        } catch (error: UnauthorizedException) {
            // The owning connection already attributed the 401; polling resumes after re-auth.
            Result.success()
        } catch (error: IOException) {
            if (runAttemptCount < MAX_RETRIES) Result.retry() else Result.success()
        }
    }

    companion object {
        const val KEY_ACCOUNT_ID = "account_id"
        const val TAG_NOTIF_POLL = "notif-poll"
        const val LEGACY_UNIQUE_PERIODIC_WORK = "notif-poll"
        const val LEGACY_UNIQUE_NOW_WORK = "notif-now"
        const val MAX_RETRIES = 3

        internal var testRepository: NotificationRepository? = null
        internal var testNotifier: Notifier? = null

        fun periodicWorkName(accountId: AccountId): String = "notif-poll-${accountId.value}"

        fun nowWorkName(accountId: AccountId): String = "notif-now-${accountId.value}"

        fun accountTag(accountId: AccountId): String = "account:${accountId.value}"

        fun enqueuePeriodic(workManager: WorkManager, accountId: AccountId) {
            val request = PeriodicWorkRequestBuilder<NotificationPollWorker>(15, TimeUnit.MINUTES)
                .setInputData(workDataOf(KEY_ACCOUNT_ID to accountId.value))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .addTag(TAG_NOTIF_POLL)
                .addTag(accountTag(accountId))
                .build()
            workManager.enqueueUniquePeriodicWork(
                periodicWorkName(accountId),
                ExistingPeriodicWorkPolicy.KEEP,
                request,
            )
        }

        fun enqueueNow(workManager: WorkManager, accountId: AccountId) {
            val request = OneTimeWorkRequestBuilder<NotificationPollWorker>()
                .setInputData(workDataOf(KEY_ACCOUNT_ID to accountId.value))
                .setConstraints(
                    Constraints.Builder()
                        .setRequiredNetworkType(NetworkType.CONNECTED)
                        .build(),
                )
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .addTag(TAG_NOTIF_POLL)
                .addTag(accountTag(accountId))
                .build()
            workManager.enqueueUniqueWork(
                nowWorkName(accountId),
                ExistingWorkPolicy.REPLACE,
                request,
            )
        }
    }
}
