package io.github.mgarmash.filex.work

import io.github.mgarmash.filex.api.UnauthorizedException
import io.github.mgarmash.filex.data.repo.CategorizedNotification
import io.github.mgarmash.filex.data.repo.NotificationRepository
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.notify.Notifier
import java.io.IOException
import kotlinx.coroutines.CancellationException

data class AccountNotificationPollResult(
    val shown: List<CategorizedNotification>,
    val offlineAccounts: Set<AccountId>,
    val unauthorizedAccounts: Set<AccountId>,
)

/** Deterministically polls every signed-in account while isolating per-account failures. */
class AccountNotificationPoller(
    private val repository: NotificationRepository,
    private val accountIdsProvider: suspend () -> List<AccountId>,
    private val notifier: Notifier,
) {
    suspend fun pollAll(): AccountNotificationPollResult {
        val shown = mutableListOf<CategorizedNotification>()
        val offline = mutableSetOf<AccountId>()
        val unauthorized = mutableSetOf<AccountId>()
        val accountIds = accountIdsProvider().distinct().sortedBy { it.value }
        for (accountId in accountIds) {
            try {
                shown += repository.poll(accountId)
            } catch (error: CancellationException) {
                throw error
            } catch (error: UnauthorizedException) {
                unauthorized += accountId
            } catch (error: IOException) {
                offline += accountId
            } catch (error: Exception) {
                offline += accountId
            }
        }
        if (shown.isNotEmpty()) {
            notifier.ensureChannels()
            notifier.notifyBell(shown)
        }
        return AccountNotificationPollResult(
            shown = shown,
            offlineAccounts = offline,
            unauthorizedAccounts = unauthorized,
        )
    }
}
