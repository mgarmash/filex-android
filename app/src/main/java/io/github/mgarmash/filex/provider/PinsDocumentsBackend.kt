package io.github.mgarmash.filex.provider

import android.content.Context
import io.github.mgarmash.filex.FilexApp
import io.github.mgarmash.filex.data.db.BaselineRow
import io.github.mgarmash.filex.data.db.PinRow
import io.github.mgarmash.filex.data.repo.AuthState
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.ServerAccount
import io.github.mgarmash.filex.sync.RunMode
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

internal data class DocumentsProviderAccount(
    val account: ServerAccount,
    val authenticationRequired: Boolean,
)

internal interface PinsDocumentsBackend {
    val filesDir: File
    fun listAccounts(): List<DocumentsProviderAccount>
    fun listPins(accountId: AccountId): List<PinRow>
    fun getPin(accountId: AccountId, pinId: Long): PinRow?
    fun findPinsByIdAnyAccount(pinId: Long): List<PinRow>
    fun loadBaseline(accountId: AccountId, pinId: Long): List<BaselineRow>
    fun scheduleSyncAfterEdit(accountId: AccountId, pinId: Long)
}

internal class ContainerPinsDocumentsBackend(context: Context) : PinsDocumentsBackend {
    private val appContext = context.applicationContext
    private val container get() = (appContext as FilexApp).container

    override val filesDir: File
        get() = appContext.filesDir

    override fun listAccounts(): List<DocumentsProviderAccount> = runBlocking {
        val repository = container.accountRepository
        repository.initialized.first { it }
        repository.observeAccounts().first().map { account ->
            DocumentsProviderAccount(
                account = account,
                authenticationRequired = repository.observeAuthState(account.id).first() !is AuthState.SignedIn,
            )
        }
    }

    override fun listPins(accountId: AccountId): List<PinRow> = runBlocking {
        container.database.pinDao().observeForAccount(accountId).first().filter { it.offlineEnabled }
    }

    override fun getPin(accountId: AccountId, pinId: Long): PinRow? = runBlocking {
        container.database.pinDao().get(accountId, pinId)?.takeIf { it.offlineEnabled }
    }

    override fun findPinsByIdAnyAccount(pinId: Long): List<PinRow> = runBlocking {
        listOfNotNull(container.database.pinDao().getByIdAnyAccount(pinId)?.takeIf { it.offlineEnabled })
    }

    override fun loadBaseline(accountId: AccountId, pinId: Long): List<BaselineRow> = runBlocking {
        container.database.baselineDao().load(accountId, pinId)
    }

    override fun scheduleSyncAfterEdit(accountId: AccountId, pinId: Long) {
        container.applicationScope.launch {
            try {
                val pin = container.database.pinDao().get(accountId, pinId)?.takeIf { it.offlineEnabled } ?: return@launch
                container.pinRepository.markQueued(pin.accountId, pin.id)
                container.syncScheduler.enqueuePin(
                    accountId = pin.accountId,
                    pinId = pin.id,
                    mode = RunMode.MANUAL,
                    expedited = false,
                    delayMillis = EDIT_SYNC_DELAY_MS,
                    replaceWhenIdle = true,
                )
            } catch (error: CancellationException) {
                throw error
            } catch (error: Exception) {
                container.appLog.w("PinsDocumentsProvider", "could not schedule sync after a document edit", error)
            }
        }
    }

    private companion object {
        const val EDIT_SYNC_DELAY_MS = 10_000L
    }
}
