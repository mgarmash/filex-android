package io.github.mgarmash.filex.ui.share

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.mgarmash.filex.data.db.ShareCacheState
import io.github.mgarmash.filex.data.repo.ShareError
import io.github.mgarmash.filex.data.repo.ShareLink
import io.github.mgarmash.filex.data.repo.ShareOperationResult
import io.github.mgarmash.filex.data.repo.ShareRepository
import io.github.mgarmash.filex.model.AccountId
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SharesUiState(
    val shares: List<ShareLink> = emptyList(),
    val showExpired: Boolean = false,
    val refreshing: Boolean = true,
    val actionInProgress: Boolean = false,
    val refreshError: ShareError? = null,
)

sealed interface SharesEvent {
    data object ShareRevoked : SharesEvent
    data class ActionFailed(val error: ShareError) : SharesEvent
}

class ShareViewModel(
    private val accountId: AccountId,
    private val repository: ShareRepository,
) : ViewModel() {
    private val showExpired = MutableStateFlow(false)
    private val refreshing = MutableStateFlow(false)
    private val actionInProgress = MutableStateFlow(false)
    private val refreshError = MutableStateFlow<ShareError?>(null)
    private val _events = MutableSharedFlow<SharesEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<SharesEvent> = _events.asSharedFlow()

    val uiState: StateFlow<SharesUiState> = combine(
        repository.observeMine(accountId),
        showExpired,
        refreshing,
        actionInProgress,
        refreshError,
    ) { shares, includeExpired, isRefreshing, isActing, error ->
        SharesUiState(
            shares = if (includeExpired) shares else shares.filter { it.state == ShareCacheState.ACTIVE },
            showExpired = includeExpired,
            refreshing = isRefreshing,
            actionInProgress = isActing,
            refreshError = error,
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SharesUiState(),
    )

    init {
        refresh()
    }

    fun refresh() {
        if (refreshing.value) return
        viewModelScope.launch {
            refreshing.value = true
            val result = try {
                repository.refreshMine(accountId)
            } finally {
                refreshing.value = false
            }
            refreshError.value = when (result) {
                ShareOperationResult.Success -> null
                is ShareOperationResult.Failure -> result.error
            }
        }
    }

    fun setShowExpired(value: Boolean) {
        showExpired.value = value
    }

    fun revoke(id: Long) {
        if (actionInProgress.value) return
        viewModelScope.launch {
            actionInProgress.value = true
            val result = try {
                repository.revoke(accountId, id)
            } finally {
                actionInProgress.value = false
            }
            when (result) {
                ShareOperationResult.Success -> _events.emit(SharesEvent.ShareRevoked)
                is ShareOperationResult.Failure -> _events.emit(SharesEvent.ActionFailed(result.error))
            }
        }
    }

    class Factory(
        private val accountId: AccountId,
        private val repository: ShareRepository,
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(ShareViewModel::class.java))
            @Suppress("UNCHECKED_CAST")
            return ShareViewModel(accountId, repository) as T
        }
    }
}
