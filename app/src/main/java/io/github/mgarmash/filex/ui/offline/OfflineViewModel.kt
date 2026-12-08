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
import io.github.mgarmash.filex.data.repo.UnpinResult
import io.github.mgarmash.filex.sync.RunMode
import io.github.mgarmash.filex.work.SyncPinWorker
import io.github.mgarmash.filex.work.SyncScheduler
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class PinListItem(
    val pin: PinRow,
    val progress: WorkInfo? = null,
)

data class OfflineUiState(
    val pins: List<PinListItem> = emptyList(),
    val pinsBytes: Long = 0,
    val cacheBytes: Long = 0,
    val actionInProgress: Boolean = false,
)

sealed interface OfflineEvent {
    data object CacheCleared : OfflineEvent
    data object Removed : OfflineEvent
    data object ActionFailed : OfflineEvent
    data class NeedsDecision(val pin: PinRow, val decision: UnpinResult.NeedsDecision) : OfflineEvent
}

class OfflineViewModel(
    private val context: Context,
    private val pinRepository: PinRepository,
    private val syncScheduler: SyncScheduler,
    workManager: WorkManager,
) : ViewModel() {
    private val cacheBytes = MutableStateFlow(0L)
    private val actionInProgress = MutableStateFlow(false)
    private val _events = MutableSharedFlow<OfflineEvent>(extraBufferCapacity = 2)
    val events: SharedFlow<OfflineEvent> = _events.asSharedFlow()

    private val workInfos = workManager.getWorkInfosFlow(
        WorkQuery.Builder.fromTags(listOf(SyncScheduler.TAG_SYNC_PIN)).build(),
    )

    val uiState: StateFlow<OfflineUiState> = combine(
        pinRepository.observePins(),
        workInfos,
        cacheBytes,
        actionInProgress,
    ) { pins, infos, cache, acting ->
        val progressByPin = infos.mapNotNull { info ->
            val pinId = info.progress.getLong(SyncPinWorker.KEY_PIN_ID, -1L)
            if (pinId >= 0 && (info.state == WorkInfo.State.RUNNING || info.state == WorkInfo.State.ENQUEUED)) {
                pinId to info
            } else {
                null
            }
        }.toMap()
        OfflineUiState(
            pins = pins.map { PinListItem(it, progressByPin[it.id]) },
            pinsBytes = pins.sumOf { it.localBytes },
            cacheBytes = cache,
            actionInProgress = acting,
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
            pinRepository.observePins().first().forEach { pin ->
                syncScheduler.enqueuePin(pin.id, RunMode.MANUAL, expedited = true, replaceWhenIdle = true)
            }
        }
    }

    fun syncNow(pinId: Long) {
        viewModelScope.launch {
            syncScheduler.enqueuePin(pinId, RunMode.MANUAL, expedited = true, replaceWhenIdle = true)
        }
    }

    fun remove(pin: PinRow, discardLocalChanges: Boolean = false) {
        viewModelScope.launch {
            actionInProgress.value = true
            val result = try {
                pinRepository.unpin(pin.id, discardLocalChanges)
            } finally {
                actionInProgress.value = false
            }
            when (result) {
                UnpinResult.Removed -> _events.emit(OfflineEvent.Removed)
                is UnpinResult.NeedsDecision -> _events.emit(OfflineEvent.NeedsDecision(pin, result))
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
        private val workManager: WorkManager,
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            OfflineViewModel(context.applicationContext, pinRepository, syncScheduler, workManager) as T
    }
}
