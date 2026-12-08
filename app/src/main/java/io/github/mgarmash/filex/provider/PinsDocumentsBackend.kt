package io.github.mgarmash.filex.provider

import android.content.Context
import io.github.mgarmash.filex.FilexApp
import io.github.mgarmash.filex.data.db.BaselineRow
import io.github.mgarmash.filex.data.db.PinRow
import io.github.mgarmash.filex.sync.RunMode
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking

internal interface PinsDocumentsBackend {
    val filesDir: File
    fun isSignedIn(): Boolean
    fun serverUrl(): String?
    fun listPins(): List<PinRow>
    fun getPin(pinId: Long): PinRow?
    fun loadBaseline(pinId: Long): List<BaselineRow>
    fun scheduleSyncAfterEdit(pinId: Long)
}

internal class ContainerPinsDocumentsBackend(context: Context) : PinsDocumentsBackend {
    private val appContext = context.applicationContext
    private val container get() = (appContext as FilexApp).container

    override val filesDir: File
        get() = appContext.filesDir

    override fun isSignedIn(): Boolean = runBlocking {
        container.accountRepository.observeAccounts().first().isNotEmpty()
    }

    override fun serverUrl(): String? = runBlocking {
        // DocumentsProvider document ids are account-unaware until T-24. Only the
        // single-account shape can be represented without attributing a pin to the wrong server.
        container.accountRepository.observeAccounts().first().singleOrNull()?.serverUrl
    }

    override fun listPins(): List<PinRow> = runBlocking {
        container.database.pinDao().observeAll().first()
    }

    override fun getPin(pinId: Long): PinRow? = runBlocking {
        container.database.pinDao().getByIdAnyAccount(pinId)
    }

    override fun loadBaseline(pinId: Long): List<BaselineRow> = runBlocking {
        container.database.baselineDao().loadAnyAccount(pinId)
    }

    override fun scheduleSyncAfterEdit(pinId: Long) {
        container.applicationScope.launch {
            try {
                val pin = container.database.pinDao().getByIdAnyAccount(pinId) ?: return@launch
                container.pinRepository.markQueued(pin.accountId, pinId)
                container.syncScheduler.enqueuePin(
                    accountId = pin.accountId,
                    pinId = pinId,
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
