package io.github.mgarmash.filex.ui.account

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.mgarmash.filex.data.repo.AccountRepository
import io.github.mgarmash.filex.data.repo.AuthState
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.ServerAccount
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class AccountListItem(
    val account: ServerAccount,
    val active: Boolean,
    val authState: AuthState,
    val signingOut: Boolean,
) {
    val requiresReauth: Boolean
        get() = authState is AuthState.Reauthenticate
}

data class AccountsUiState(
    val items: List<AccountListItem> = emptyList(),
    val loaded: Boolean = false,
)

sealed interface AccountsEvent {
    data object AccountSignedOut : AccountsEvent
}

class AccountViewModel(
    private val repository: AccountRepository,
) : ViewModel() {
    private val _events = MutableSharedFlow<AccountsEvent>(extraBufferCapacity = 1)
    val events: SharedFlow<AccountsEvent> = _events.asSharedFlow()

    val uiState: StateFlow<AccountsUiState> = combine(
        repository.observeAccounts(),
        repository.activeAccountId,
        repository.observeAuthStates(),
        repository.signingOutAccountIds,
    ) { accounts, activeAccountId, authStates, signingOut ->
        AccountsUiState(
            items = accounts.map { account ->
                AccountListItem(
                    account = account,
                    active = account.id == activeAccountId,
                    authState = authStates[account.id] ?: AuthState.SignedOut,
                    signingOut = account.id in signingOut,
                )
            },
            loaded = true,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AccountsUiState())

    fun selectActive(accountId: AccountId) {
        viewModelScope.launch { repository.selectActive(accountId) }
    }

    fun rename(accountId: AccountId, displayName: String?) {
        viewModelScope.launch { repository.rename(accountId, displayName) }
    }

    fun signOut(accountId: AccountId) {
        viewModelScope.launch {
            repository.signOut(accountId)
            _events.emit(AccountsEvent.AccountSignedOut)
        }
    }

    class Factory(
        private val repository: AccountRepository,
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(AccountViewModel::class.java))
            @Suppress("UNCHECKED_CAST")
            return AccountViewModel(repository) as T
        }
    }
}
