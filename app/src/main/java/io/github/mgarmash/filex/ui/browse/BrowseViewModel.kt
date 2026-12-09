package io.github.mgarmash.filex.ui.browse

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.mgarmash.filex.data.repo.Availability
import io.github.mgarmash.filex.data.repo.BrowseRepository
import io.github.mgarmash.filex.data.repo.PinRepository
import io.github.mgarmash.filex.data.repo.RefreshError
import io.github.mgarmash.filex.data.repo.RefreshResult
import io.github.mgarmash.filex.data.db.PinRow
import io.github.mgarmash.filex.data.settings.BrowseSort
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.data.settings.SyncInterval
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.RemoteEntry
import io.github.mgarmash.filex.model.RemotePath
import io.github.mgarmash.filex.ui.offline.PinBadgeState
import io.github.mgarmash.filex.ui.offline.aggregatePinFreshness
import io.github.mgarmash.filex.ui.offline.networkAvailableFlow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

data class BrowseUiState(
    val entries: List<RemoteEntry> = emptyList(),
    val fetchedAt: Long? = null,
    val readOnly: Boolean = false,
    val refreshError: RefreshError? = null,
    val sort: BrowseSort = BrowseSort(),
    val refreshing: Boolean = false,
    val actionInProgress: Boolean = false,
    val loaded: Boolean = false,
    val availability: Map<String, PinBadgeState> = emptyMap(),
    val offlineOnly: Boolean = false,
    val networkAvailable: Boolean = true,
) {
    val hasCache: Boolean
        get() = fetchedAt != null
}

private data class BrowseDisplayInputs(
    val sort: BrowseSort,
    val syncInterval: SyncInterval,
    val nowMillis: Long,
    val networkAvailable: Boolean,
)

private fun pinBadgeState(
    entry: RemoteEntry,
    availability: Availability,
    pins: List<PinRow>,
    inputs: BrowseDisplayInputs,
): PinBadgeState {
    val offlinePins = pins.filter { it.offlineEnabled }
    val covering = offlinePins
        .filter { PinRepository.rowCovers(it.remotePath, it.kind, entry.path) }
        .maxByOrNull { it.remotePath.length }
    val descendants = if (entry.type == io.github.mgarmash.filex.model.EntryType.DIR) {
        offlinePins.filter { row ->
            row.id != covering?.id && PinRepository.pinIsInside(RemotePath.parse(row.remotePath), entry.path)
        }
    } else {
        emptyList()
    }
    val relevant = (listOfNotNull(covering) + descendants).distinctBy { it.id }
    return PinBadgeState(
        availability = availability,
        freshness = aggregatePinFreshness(relevant, inputs.syncInterval, inputs.nowMillis),
        lastSuccessAt = relevant.mapNotNull { it.lastSuccessAt }.maxOrNull(),
        pinId = covering?.id,
        favorite = pins.any { it.remotePath == entry.path.toString() },
    )
}

sealed interface BrowseEvent {
    data object FolderCreated : BrowseEvent
    data object EntryDeleted : BrowseEvent
    data class ActionFailed(val error: RefreshError) : BrowseEvent
}

class BrowseViewModel(
    private val accountId: AccountId,
    private val path: String,
    context: Context,
    private val repository: BrowseRepository,
    private val settingsStore: SettingsStore,
    private val pinRepository: PinRepository? = null,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val refreshing = MutableStateFlow(false)
    private val actionInProgress = MutableStateFlow(false)
    private val _events = MutableSharedFlow<BrowseEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<BrowseEvent> = _events.asSharedFlow()

    private val freshnessClock = flow {
        while (true) {
            emit(nowMillis())
            delay(FRESHNESS_TICK_MS)
        }
    }
    private val displayInputs = combine(
        settingsStore.browseSort,
        settingsStore.syncInterval,
        freshnessClock,
        networkAvailableFlow(context.applicationContext),
    ) { sort, interval, now, networkAvailable ->
        BrowseDisplayInputs(sort, interval, now, networkAvailable)
    }

    private val folderWithPins = combine(
        repository.observeFolder(accountId, path),
        pinRepository?.observePins(accountId) ?: flowOf(emptyList()),
    ) { folder, pins -> folder to pins }

    val uiState: StateFlow<BrowseUiState> = combine(
        folderWithPins,
        displayInputs,
        refreshing,
        actionInProgress,
    ) { folderAndPins, inputs, isRefreshing, isActing ->
        val (folder, pins) = folderAndPins
        val sort = inputs.sort
        val localFallback = if (folder.entries.isEmpty() && folder.refreshError != null && pinRepository != null) {
            pinRepository.localChildren(accountId, path).orEmpty()
        } else {
            emptyList()
        }
        val entries = if (localFallback.isNotEmpty()) localFallback else folder.entries
        val availability = if (pinRepository == null) {
            emptyMap()
        } else {
            entries.associate { entry ->
                val entryAvailability = pinRepository.availabilityFor(accountId, entry.path.toString(), pins)
                entry.path.toString() to pinBadgeState(
                    entry = entry,
                    availability = entryAvailability,
                    pins = pins,
                    inputs = inputs,
                )
            }
        }
        BrowseUiState(
            entries = entries,
            fetchedAt = folder.fetchedAt ?: localFallback.isNotEmpty().takeIf { it }?.let { nowMillis() },
            readOnly = folder.readOnly,
            refreshError = folder.refreshError,
            sort = sort,
            refreshing = isRefreshing,
            actionInProgress = isActing,
            loaded = true,
            availability = availability,
            offlineOnly = localFallback.isNotEmpty(),
            networkAvailable = inputs.networkAvailable,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BrowseUiState(),
    )

    init {
        viewModelScope.launch {
            val current = repository.observeFolder(accountId, path).first()
            val age = current.fetchedAt?.let { nowMillis() - it }
            if (age == null || age >= REFRESH_AFTER_MS) {
                refresh()
            }
        }
    }

    fun refresh() {
        if (refreshing.value) return
        viewModelScope.launch {
            refreshing.value = true
            try {
                repository.refresh(accountId, path)
            } finally {
                refreshing.value = false
            }
        }
    }

    fun setSort(sort: BrowseSort) {
        viewModelScope.launch {
            settingsStore.setBrowseSort(sort)
        }
    }

    fun createFolder(name: String) {
        if (actionInProgress.value || !BrowseRepository.isValidNewFolderName(name)) return
        viewModelScope.launch {
            actionInProgress.value = true
            val result = try {
                repository.createFolder(accountId, path, name)
            } finally {
                actionInProgress.value = false
            }
            when (result) {
                RefreshResult.Success -> _events.emit(BrowseEvent.FolderCreated)
                is RefreshResult.Failure -> _events.emit(BrowseEvent.ActionFailed(result.error))
            }
        }
    }

    fun delete(entry: RemoteEntry) {
        if (actionInProgress.value) return
        viewModelScope.launch {
            actionInProgress.value = true
            val result = try {
                repository.delete(accountId, entry.path.toString())
            } finally {
                actionInProgress.value = false
            }
            when (result) {
                RefreshResult.Success -> _events.emit(BrowseEvent.EntryDeleted)
                is RefreshResult.Failure -> _events.emit(BrowseEvent.ActionFailed(result.error))
            }
        }
    }

    class Factory(
        private val accountId: AccountId,
        private val path: String,
        private val context: Context,
        private val repository: BrowseRepository,
        private val settingsStore: SettingsStore,
        private val pinRepository: PinRepository? = null,
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(BrowseViewModel::class.java))
            @Suppress("UNCHECKED_CAST")
            return BrowseViewModel(accountId, path, context.applicationContext, repository, settingsStore, pinRepository) as T
        }
    }

    companion object {
        const val REFRESH_AFTER_MS = 30_000L
        private const val FRESHNESS_TICK_MS = 30_000L
    }
}
