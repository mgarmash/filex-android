package io.github.mgarmash.filex.ui.browse

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.mgarmash.filex.data.repo.BrowseRepository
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
    private val nowMillis: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val refreshing = MutableStateFlow(false)
    private val actionInProgress = MutableStateFlow(false)
    private val _events = MutableSharedFlow<BrowseEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<BrowseEvent> = _events.asSharedFlow()

    val uiState: StateFlow<BrowseUiState> = combine(
        repository.observeFolder(path),
        settingsStore.browseSort,
        refreshing,
        actionInProgress,
    ) { folder, sort, isRefreshing, isActing ->
        BrowseUiState(
            entries = folder.entries,
            fetchedAt = folder.fetchedAt,
            readOnly = folder.readOnly,
            refreshError = folder.refreshError,
            sort = sort,
            refreshing = isRefreshing,
            actionInProgress = isActing,
            loaded = true,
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
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(BrowseViewModel::class.java))
            @Suppress("UNCHECKED_CAST")
            return BrowseViewModel(path, repository, settingsStore) as T
        }
    }

    companion object {
        const val REFRESH_AFTER_MS = 30_000L
    }
}
