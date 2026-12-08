package io.github.mgarmash.filex.provider

import android.content.Context
import io.github.mgarmash.filex.FilexApp
import io.github.mgarmash.filex.data.db.BaselineRow
import io.github.mgarmash.filex.data.db.PinRow
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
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
        container.settingsStore.account.first() != null
    }

    override fun serverUrl(): String? = runBlocking {
        container.settingsStore.serverUrl.first()
    }

    override fun listPins(): List<PinRow> = runBlocking {
        container.database.pinDao().observeAll().first()
    }

    override fun getPin(pinId: Long): PinRow? = runBlocking {
        // TODO(T-22): carry account identity in provider ids instead of using the legacy shim.
        container.database.pinDao().get(LEGACY_ACCOUNT_ID, pinId)
    }

    override fun loadBaseline(pinId: Long): List<BaselineRow> = runBlocking {
        // TODO(T-22): resolve the owning account explicitly instead of using the legacy shim.
        container.database.baselineDao().load(LEGACY_ACCOUNT_ID, pinId)
    }

    override fun scheduleSyncAfterEdit(pinId: Long) {
        container.applicationScope.launch {
            try {
                container.pinRepository.markQueued(pinId)
                container.syncScheduler.enqueuePin(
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
