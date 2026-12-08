package io.github.mgarmash.filex.ui.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.mgarmash.filex.data.repo.Availability
import io.github.mgarmash.filex.data.repo.BrowseRepository
import io.github.mgarmash.filex.data.repo.PinRepository
import io.github.mgarmash.filex.data.repo.RefreshError
import io.github.mgarmash.filex.data.repo.RefreshResult
import io.github.mgarmash.filex.data.settings.BrowseSort
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.model.RemoteEntry
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.stateIn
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
    val availability: Map<String, Availability> = emptyMap(),
    val offlineOnly: Boolean = false,
) {
    val hasCache: Boolean
        get() = fetchedAt != null
}

sealed interface BrowseEvent {
    data object FolderCreated : BrowseEvent
    data object EntryDeleted : BrowseEvent
    data class ActionFailed(val error: RefreshError) : BrowseEvent
}

class BrowseViewModel(
    private val path: String,
    private val repository: BrowseRepository,
    private val settingsStore: SettingsStore,
    private val pinRepository: PinRepository? = null,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val refreshing = MutableStateFlow(false)
    private val actionInProgress = MutableStateFlow(false)
    private val _events = MutableSharedFlow<BrowseEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<BrowseEvent> = _events.asSharedFlow()

    private val folderWithPins = combine(
        repository.observeFolder(path),
        pinRepository?.observePins() ?: flowOf(emptyList()),
    ) { folder, pins -> folder to pins }

    val uiState: StateFlow<BrowseUiState> = combine(
        folderWithPins,
        settingsStore.browseSort,
        refreshing,
        actionInProgress,
    ) { folderAndPins, sort, isRefreshing, isActing ->
        val (folder, pins) = folderAndPins
        val localFallback = if (folder.entries.isEmpty() && folder.refreshError != null && pinRepository != null) {
            pinRepository.localChildren(path).orEmpty()
        } else {
            emptyList()
        }
        val entries = if (localFallback.isNotEmpty()) localFallback else folder.entries
        val availability = if (pinRepository == null) {
            emptyMap()
        } else {
            entries.associate { entry ->
                entry.path.toString() to pinRepository.availabilityFor(entry.path.toString(), pins)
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
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = BrowseUiState(),
    )

    init {
        viewModelScope.launch {
            val current = repository.observeFolder(path).first()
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
                repository.refresh(path)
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
                repository.createFolder(path, name)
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
                repository.delete(entry.path.toString())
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
        private val path: String,
        private val repository: BrowseRepository,
        private val settingsStore: SettingsStore,
        private val pinRepository: PinRepository? = null,
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(BrowseViewModel::class.java))
            @Suppress("UNCHECKED_CAST")
            return BrowseViewModel(path, repository, settingsStore, pinRepository) as T
        }
    }

    companion object {
        const val REFRESH_AFTER_MS = 30_000L
    }
}
