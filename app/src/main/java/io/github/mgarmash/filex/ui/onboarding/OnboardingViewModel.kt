package io.github.mgarmash.filex.ui.onboarding

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import io.github.mgarmash.filex.api.auth.PkceAttempt
import io.github.mgarmash.filex.data.repo.AccountRepository
import io.github.mgarmash.filex.data.repo.AuthResult
import io.github.mgarmash.filex.data.repo.ServerCheckFailure
import io.github.mgarmash.filex.data.repo.ServerCheckResult
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.ServerInfo
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

enum class OnboardingStep {
    SERVER,
    SIGN_IN,
    WAITING_FOR_BROWSER,
}

data class OnboardingUiState(
    val step: OnboardingStep,
    val serverUrlInput: String = "",
    val checkedServerUrl: String? = null,
    val serverInfo: ServerInfo? = null,
    val oldServerWarning: Boolean = false,
    val checkingServer: Boolean = false,
    val serverError: ServerCheckFailure? = null,
    val signingIn: Boolean = false,
    val authError: AuthResult? = null,
    val browserUrlToOpen: String? = null,
    val authSucceeded: Boolean = false,
    val authenticatedAccountId: AccountId? = null,
)

class OnboardingViewModel(
    private val repository: AccountRepository,
    private val reauth: Boolean,
    private val reauthAccountId: AccountId? = null,
) : ViewModel() {
    var uiState by mutableStateOf(
        OnboardingUiState(step = if (reauth) OnboardingStep.SIGN_IN else OnboardingStep.SERVER),
    )
        private set

    init {
        if (reauth) {
            viewModelScope.launch {
                repository.observeAccounts().collect { accounts ->
                    val targetAccountId = reauthAccountId ?: repository.activeAccountId.value
                    val account = accounts.firstOrNull { it.id == targetAccountId }
                    if (account != null && uiState.checkedServerUrl == null) {
                        uiState = uiState.copy(
                            serverUrlInput = account.serverUrl,
                            checkedServerUrl = account.serverUrl,
                            serverInfo = account.serverInfo,
                            oldServerWarning = AccountRepository.isReleaseBefore062(
                                account.serverInfo?.release.orEmpty(),
                            ),
                        )
                    }
                }
            }
        }
        viewModelScope.launch {
            repository.browserAuthResults.collectLatest { result ->
                if (uiState.step == OnboardingStep.WAITING_FOR_BROWSER && !uiState.authSucceeded) {
                    finishAuthAttempt(result, stayInWaitingStep = true)
                }
            }
        }
        viewModelScope.launch {
            repository.pendingAuth.collectLatest { pending ->
                if (pending != null && repository.isPendingAuthExpired(pending)) {
                    repository.clearPendingAuth()
                    if (uiState.step == OnboardingStep.WAITING_FOR_BROWSER) {
                        uiState = uiState.copy(
                            step = OnboardingStep.SIGN_IN,
                            signingIn = false,
                            authError = AuthResult.AttemptExpired,
                        )
                    }
                }
            }
        }
    }

    fun updateServerUrl(value: String) {
        uiState = uiState.copy(serverUrlInput = value, serverError = null)
    }

    fun continueServer() {
        if (uiState.checkingServer) return
        uiState = uiState.copy(checkingServer = true, serverError = null, authError = null)
        viewModelScope.launch {
            when (val result = repository.checkServer(uiState.serverUrlInput)) {
                is ServerCheckResult.Success -> {
                    uiState = uiState.copy(
                        step = OnboardingStep.SIGN_IN,
                        checkedServerUrl = result.serverUrl,
                        serverInfo = result.serverInfo,
                        oldServerWarning = result.oldServerWarning,
                        checkingServer = false,
                        serverError = null,
                    )
                }
                is ServerCheckResult.Failure -> {
                    uiState = uiState.copy(
                        checkingServer = false,
                        serverError = result.failure,
                    )
                }
            }
        }
    }

    fun backToServerStep() {
        if (reauth) return
        uiState = uiState.copy(step = OnboardingStep.SERVER, authError = null)
    }

    fun startBrowserSignIn() {
        val serverUrl = uiState.checkedServerUrl ?: return
        if (uiState.signingIn) return
        uiState = uiState.copy(signingIn = true, authError = null)
        viewModelScope.launch {
            val pending = if (reauth) {
                val accountId = reauthAccountId ?: repository.activeAccountId.value ?: return@launch
                repository.beginReauthenticate(accountId)
            } else {
                repository.beginAddAccount(serverUrl)
            }
            val loginUrl = PkceAttempt(pending.state, pending.verifier).loginUrl(pending.serverUrl)
            uiState = uiState.copy(
                step = OnboardingStep.WAITING_FOR_BROWSER,
                signingIn = false,
                browserUrlToOpen = loginUrl,
            )
        }
    }

    fun consumeBrowserUrl() {
        uiState = uiState.copy(browserUrlToOpen = null)
    }

    fun cancelBrowserSignIn() {
        viewModelScope.launch { repository.clearPendingAuth() }
        uiState = uiState.copy(step = OnboardingStep.SIGN_IN, signingIn = false, authError = null)
    }

    fun submitManualCode(code: String) {
        if (code.isBlank() || uiState.signingIn) return
        uiState = uiState.copy(signingIn = true, authError = null)
        viewModelScope.launch {
            val pending = repository.pendingAuth.first()
            val result = when {
                pending == null -> AuthResult.StateMismatch
                repository.isPendingAuthExpired(pending) -> {
                    repository.clearPendingAuth()
                    AuthResult.AttemptExpired
                }
                else -> repository.completeBrowserSignIn(pending.state, code)
            }
            finishAuthAttempt(result, stayInWaitingStep = true)
        }
    }

    fun submitToken(token: String) {
        val serverUrl = uiState.checkedServerUrl ?: return
        if (token.isBlank() || uiState.signingIn) return
        uiState = uiState.copy(signingIn = true, authError = null)
        viewModelScope.launch {
            finishAuthAttempt(
                repository.signInWithToken(
                    serverUrl,
                    token,
                    reauthenticateAccountId = if (reauth) reauthAccountId ?: repository.activeAccountId.value else null,
                ),
                stayInWaitingStep = false,
            )
        }
    }

    fun clearAuthError() {
        uiState = uiState.copy(authError = null)
    }

    private fun finishAuthAttempt(result: AuthResult, stayInWaitingStep: Boolean) {
        if (result is AuthResult.Success) {
            uiState = uiState.copy(
                signingIn = false,
                authError = null,
                authSucceeded = true,
                authenticatedAccountId = result.accountId,
            )
            return
        }
        val backToSignIn = result == AuthResult.StateMismatch || result == AuthResult.AttemptExpired
        uiState = uiState.copy(
            step = when {
                backToSignIn -> OnboardingStep.SIGN_IN
                stayInWaitingStep -> OnboardingStep.WAITING_FOR_BROWSER
                else -> uiState.step
            },
            signingIn = false,
            authError = result,
        )
    }

    class Factory(
        private val repository: AccountRepository,
        private val reauth: Boolean,
        private val reauthAccountId: AccountId? = null,
    ) : ViewModelProvider.Factory {
        override fun <T : ViewModel> create(modelClass: Class<T>): T {
            require(modelClass.isAssignableFrom(OnboardingViewModel::class.java))
            @Suppress("UNCHECKED_CAST")
            return OnboardingViewModel(repository, reauth, reauthAccountId) as T
        }
    }
}
