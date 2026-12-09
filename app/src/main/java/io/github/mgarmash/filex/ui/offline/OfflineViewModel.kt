package io.github.mgarmash.filex.ui.offline

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.work.WorkInfo
import androidx.work.WorkManager
import androidx.work.WorkQuery
import io.github.mgarmash.filex.data.db.PinRow
import io.github.mgarmash.filex.data.db.PinStatus
import io.github.mgarmash.filex.data.repo.PinRepository
import io.github.mgarmash.filex.data.repo.PinResult
import io.github.mgarmash.filex.data.repo.UnpinResult
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.data.settings.SyncInterval
import io.github.mgarmash.filex.model.RemotePath
import io.github.mgarmash.filex.sync.RunMode
import io.github.mgarmash.filex.work.SyncPinWorker
import io.github.mgarmash.filex.work.SyncScheduler
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PinListItem(
    val pin: PinRow,
    val progress: WorkInfo? = null,
    val freshness: PinFreshness = PinFreshness.OFFLINE_UNKNOWN,
    val coveringPin: PinRow? = null,
)

data class OfflineUiState(
    val pins: List<PinListItem> = emptyList(),
    val pinsBytes: Long = 0,
    val cacheBytes: Long = 0,
    val actionInProgress: Boolean = false,
    val networkAvailable: Boolean = true,
)

private data class FreshnessContext(
    val interval: SyncInterval,
    val nowMillis: Long,
    val networkAvailable: Boolean,
)

sealed interface OfflineEvent {
    data object CacheCleared : OfflineEvent
    data object Removed : OfflineEvent
    data object OfflineEnabled : OfflineEvent
    data object OfflineDisabled : OfflineEvent
    data object ActionFailed : OfflineEvent
    data class CoveredByParent(val parentPath: String) : OfflineEvent
    data class NeedsDecision(
        val pin: PinRow,
        val decision: UnpinResult.NeedsDecision,
        val disableOnly: Boolean,
    ) : OfflineEvent
}

internal suspend fun enqueueManualSyncAll(
    pinRepository: PinRepository,
    syncScheduler: SyncScheduler,
) {
    pinRepository.observeAllPins().first().filter { it.offlineEnabled }.forEach { pin ->
        if (pin.status != PinStatus.SYNCING) pinRepository.markQueued(pin.accountId, pin.id)
        syncScheduler.enqueuePin(pin.accountId, pin.id, RunMode.MANUAL, expedited = true, replaceWhenIdle = true)
    }
}

class OfflineViewModel(
    private val context: Context,
    private val pinRepository: PinRepository,
    private val syncScheduler: SyncScheduler,
    private val settingsStore: SettingsStore,
    workManager: WorkManager,
) : ViewModel() {
    private val cacheBytes = MutableStateFlow(0L)
    private val actionInProgress = MutableStateFlow(false)
    private val _events = MutableSharedFlow<OfflineEvent>(extraBufferCapacity = 2)
    val events: SharedFlow<OfflineEvent> = _events.asSharedFlow()

    private val workInfos = workManager.getWorkInfosFlow(
        WorkQuery.Builder.fromTags(listOf(SyncScheduler.TAG_SYNC_PIN)).build(),
    )

    private val freshnessClock = flow {
        while (true) {
            emit(System.currentTimeMillis())
            delay(FRESHNESS_TICK_MS)
        }
    }
    private val networkAvailable = networkAvailableFlow(context)
    private val freshnessContext = combine(
        settingsStore.syncInterval,
        freshnessClock,
        networkAvailable,
    ) { interval, now, available -> FreshnessContext(interval, now, available) }

    val uiState: StateFlow<OfflineUiState> = combine(
        pinRepository.observeAllPins(),
        workInfos,
        cacheBytes,
        actionInProgress,
        freshnessContext,
    ) { pins, infos, cache, acting, freshness ->
        val progressByPin = infos.mapNotNull { info ->
            val pinId = info.progress.getLong(SyncPinWorker.KEY_PIN_ID, -1L)
            if (pinId >= 0 && (info.state == WorkInfo.State.RUNNING || info.state == WorkInfo.State.ENQUEUED)) {
                pinId to info
            } else {
                null
            }
        }.toMap()
        val offlinePins = pins.filter { it.offlineEnabled }
        OfflineUiState(
            pins = pins.map { pin ->
                val covering = if (pin.offlineEnabled) {
                    null
                } else {
                    val remote = RemotePath.parse(pin.remotePath)
                    offlinePins
                        .filter { PinRepository.rowCovers(it.remotePath, it.kind, remote) }
                        .maxByOrNull { it.remotePath.length }
                }
                PinListItem(
                    pin = pin,
                    progress = if (pin.offlineEnabled) progressByPin[pin.id] else null,
                    freshness = if (pin.offlineEnabled) {
                        classifyPinFreshness(pin, freshness.interval, freshness.nowMillis)
                    } else {
                        PinFreshness.OFFLINE_UNKNOWN
                    },
                    coveringPin = covering,
                )
            },
            pinsBytes = pins.filter { it.offlineEnabled }.sumOf { it.localBytes },
            cacheBytes = cache,
            actionInProgress = acting,
            networkAvailable = freshness.networkAvailable,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), OfflineUiState())

    init {
        refreshCacheSize()
    }

    fun refreshCacheSize() {
        viewModelScope.launch {
            cacheBytes.value = withContext(Dispatchers.IO) { directoryBytes(File(context.cacheDir, "open")) }
        }
    }

    fun clearCache() {
        viewModelScope.launch {
            actionInProgress.value = true
            try {
                withContext(Dispatchers.IO) {
                    File(context.cacheDir, "open").listFiles()?.forEach { it.deleteRecursively() }
                }
                refreshCacheSize()
                _events.emit(OfflineEvent.CacheCleared)
            } finally {
                actionInProgress.value = false
            }
        }
    }

    fun syncAll() {
        viewModelScope.launch {
            enqueueManualSyncAll(pinRepository, syncScheduler)
        }
    }

    fun syncNow(pin: PinRow) {
        if (!pin.offlineEnabled) return
        viewModelScope.launch {
            if (pin.status != PinStatus.SYNCING) pinRepository.markQueued(pin.accountId, pin.id)
            syncScheduler.enqueuePin(pin.accountId, pin.id, RunMode.MANUAL, expedited = true, replaceWhenIdle = true)
        }
    }

    fun enableOffline(pin: PinRow) {
        if (actionInProgress.value || pin.offlineEnabled) return
        viewModelScope.launch {
            actionInProgress.value = true
            val result = try {
                pinRepository.enableOffline(pin.accountId, pin.id)
            } finally {
                actionInProgress.value = false
            }
            when (result) {
                is PinResult.Pinned -> {
                    result.absorbedPinIds.forEach { syncScheduler.cancelPin(pin.accountId, it) }
                    syncScheduler.enqueuePin(pin.accountId, result.pinId, RunMode.MANUAL, expedited = true, replaceWhenIdle = true)
                    _events.emit(OfflineEvent.OfflineEnabled)
                }
                is PinResult.AlreadyPinned -> _events.emit(OfflineEvent.OfflineEnabled)
                is PinResult.CoveredByParent -> _events.emit(OfflineEvent.CoveredByParent(result.parentPath))
                is PinResult.Error -> _events.emit(OfflineEvent.ActionFailed)
            }
        }
    }

    fun disableOffline(pin: PinRow, discardLocalChanges: Boolean = false) {
        if (actionInProgress.value || !pin.offlineEnabled) return
        viewModelScope.launch {
            actionInProgress.value = true
            syncScheduler.cancelPin(pin.accountId, pin.id)
            val result = try {
                pinRepository.disableOffline(pin.accountId, pin.id, discardLocalChanges)
            } finally {
                actionInProgress.value = false
            }
            when (result) {
                UnpinResult.Removed -> _events.emit(OfflineEvent.OfflineDisabled)
                is UnpinResult.NeedsDecision -> _events.emit(OfflineEvent.NeedsDecision(pin, result, disableOnly = true))
                UnpinResult.Missing, is UnpinResult.Error -> _events.emit(OfflineEvent.ActionFailed)
            }
        }
    }

    fun remove(pin: PinRow, discardLocalChanges: Boolean = false) {
        viewModelScope.launch {
            actionInProgress.value = true
            val result = try {
                pinRepository.unpin(pin.accountId, pin.id, discardLocalChanges)
            } finally {
                actionInProgress.value = false
            }
            when (result) {
                UnpinResult.Removed -> _events.emit(OfflineEvent.Removed)
                is UnpinResult.NeedsDecision -> _events.emit(OfflineEvent.NeedsDecision(pin, result, disableOnly = false))
                UnpinResult.Missing, is UnpinResult.Error -> _events.emit(OfflineEvent.ActionFailed)
            }
        }
    }

    private fun directoryBytes(file: File): Long = when {
        file.isFile -> file.length()
        file.isDirectory -> file.listFiles()?.sumOf(::directoryBytes) ?: 0L
        else -> 0L
    }

    class Factory(
        private val context: Context,
        private val pinRepository: PinRepository,
        private val syncScheduler: SyncScheduler,
        private val settingsStore: SettingsStore,
        private val workManager: WorkManager,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            OfflineViewModel(context.applicationContext, pinRepository, syncScheduler, settingsStore, workManager) as T
    }

    companion object {
        private const val FRESHNESS_TICK_MS = 30_000L
    }
}
