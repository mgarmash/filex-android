package io.github.mgarmash.filex.data.repo

import io.github.mgarmash.filex.api.FilexApi
import io.github.mgarmash.filex.api.FilexApiException
import io.github.mgarmash.filex.api.FilexClient
import io.github.mgarmash.filex.api.UnauthorizedException
import io.github.mgarmash.filex.api.auth.PkceAttempt
import io.github.mgarmash.filex.data.db.AccountDao
import io.github.mgarmash.filex.data.db.AccountRow
import io.github.mgarmash.filex.data.db.encodeServerInfoJson
import io.github.mgarmash.filex.data.db.toServerAccount
import io.github.mgarmash.filex.data.secure.TokenStore
import io.github.mgarmash.filex.data.settings.PendingAuth
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.model.Account
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import io.github.mgarmash.filex.model.ServerInfo
import java.io.IOException
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.cert.CertPathValidatorException
import java.security.cert.X509Certificate
import javax.net.ssl.SSLHandshakeException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

typealias FilexApiFactory = (baseUrl: String, tokenProvider: () -> String?) -> FilexApi

sealed interface AuthState {
    data object SignedOut : AuthState
    data class SignedIn(val account: Account, val serverInfo: ServerInfo) : AuthState
    data class Reauthenticate(val account: Account) : AuthState
}

enum class ServerCheckErrorKind {
    INVALID_URL,
    UNREACHABLE,
    TLS,
    NOT_FILEX,
}

data class ServerCheckFailure(
    val kind: ServerCheckErrorKind,
    val serverUrl: String,
    val tlsIssuer: String? = null,
    val detail: String? = null,
)

sealed interface ServerCheckResult {
    data class Success(
        val serverUrl: String,
        val serverInfo: ServerInfo,
        val oldServerWarning: Boolean,
    ) : ServerCheckResult

    data class Failure(val failure: ServerCheckFailure) : ServerCheckResult
}

sealed interface AuthResult {
    data object Success : AuthResult
    data object TokenRejected : AuthResult
    data object DifferentUser : AuthResult
    data object StateMismatch : AuthResult
    data object AttemptExpired : AuthResult
    data class ServerCheckFailed(val failure: ServerCheckFailure) : AuthResult
    data class Failed(val detail: String?) : AuthResult
}

class AccountRepository(
    private val settingsStore: SettingsStore,
    private val tokenStore: TokenStore,
    private val apiFactory: FilexApiFactory,
    private val tokenProvider: () -> String?,
    private val cancelWork: suspend () -> Unit = {},
    private val wipeLocalData: suspend () -> Unit = {},
    private val beforeSignOut: suspend () -> Unit = {},
    private val onSignedIn: suspend (FilexApi) -> Unit = {},
    private val legacyAccountDaoProvider: (() -> AccountDao)? = null,
    private val nowMillis: () -> Long = System::currentTimeMillis,
    scope: CoroutineScope,
) {
    // TODO(T-21): replace this single-account credential shim with account-scoped authentication state.
    private val legacyAccountId = LEGACY_ACCOUNT_ID

    private val _authState = MutableStateFlow<AuthState>(AuthState.SignedOut)
    val authState: StateFlow<AuthState> = _authState.asStateFlow()

    private val _serverUrl = MutableStateFlow<String?>(null)
    val serverUrl: StateFlow<String?> = _serverUrl.asStateFlow()

    private val _onboardingDone = MutableStateFlow(false)
    val onboardingDone: StateFlow<Boolean> = _onboardingDone.asStateFlow()

    private val _serverInfo = MutableStateFlow<ServerInfo?>(null)
    val serverInfo: StateFlow<ServerInfo?> = _serverInfo.asStateFlow()

    private val _initialized = MutableStateFlow(false)
    val initialized: StateFlow<Boolean> = _initialized.asStateFlow()

    val pendingAuth: Flow<PendingAuth?> = settingsStore.pendingAuth

    init {
        scope.launch {
            val storedAccount = legacyAccountDaoProvider?.invoke()?.get(legacyAccountId)?.toServerAccount()
            val account = storedAccount?.let { Account(it.userId, it.email, it.username, it.locale) }
                ?: settingsStore.account.first()
            val serverInfo = storedAccount?.serverInfo ?: settingsStore.serverInfo.first()?.serverInfo
            val storedServerUrl = storedAccount?.serverUrl?.takeUnless { it.isEmpty() } ?: settingsStore.serverUrl.first()
            val done = settingsStore.onboardingDone.first()
            val token = tokenStore.read(legacyAccountId)

            _serverUrl.value = storedServerUrl
            _onboardingDone.value = done
            _serverInfo.value = serverInfo
            _authState.value = when {
                !done || account == null || serverInfo == null -> AuthState.SignedOut
                token == null -> AuthState.Reauthenticate(account)
                else -> AuthState.SignedIn(account, serverInfo)
            }
            _initialized.value = true
            if (_authState.value is AuthState.SignedIn) {
                scope.launch { refreshServerInfo() }
            }
        }
    }

    fun onUnauthorizedResponse() {
        _authState.update { current ->
            when (current) {
                is AuthState.SignedIn -> AuthState.Reauthenticate(current.account)
                else -> current
            }
        }
    }

    suspend fun refreshServerInfo() {
        val baseUrl = _serverUrl.value ?: return
        try {
            val serverInfo = apiFactory(baseUrl, tokenProvider).capabilities()
            settingsStore.setServerInfo(serverInfo, nowMillis())
            _serverInfo.value = serverInfo
            _authState.update { current ->
                when (current) {
                    is AuthState.SignedIn -> current.copy(serverInfo = serverInfo)
                    else -> current
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: UnauthorizedException) {
            onUnauthorizedResponse()
        } catch (error: IOException) {
            // Capabilities are refreshed opportunistically; the cached copy remains authoritative.
        }
    }

    suspend fun refreshAccount() {
        val baseUrl = _serverUrl.value ?: return
        try {
            val client = apiFactory(baseUrl, tokenProvider)
            val account = client.me()
            val serverInfo = client.capabilities()
            settingsStore.setAccount(account)
            settingsStore.setServerInfo(serverInfo, nowMillis())
            _serverInfo.value = serverInfo
            _authState.update { current ->
                when (current) {
                    is AuthState.SignedIn -> AuthState.SignedIn(account, serverInfo)
                    else -> current
                }
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: UnauthorizedException) {
            onUnauthorizedResponse()
        } catch (error: IOException) {
            // A pull-to-refresh network failure leaves the cached account visible.
        }
    }

    suspend fun checkServer(rawUrl: String): ServerCheckResult {
        val normalized = try {
            FilexClient.normalizeBaseUrl(rawUrl)
        } catch (error: IllegalArgumentException) {
            return ServerCheckResult.Failure(
                ServerCheckFailure(
                    kind = ServerCheckErrorKind.INVALID_URL,
                    serverUrl = rawUrl.trim(),
                    detail = error.message,
                ),
            )
        }
        val client = apiFactory(normalized) { null }

        val healthy = try {
            client.health()
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            return ServerCheckResult.Failure(classifyServerFailure(error, normalized))
        }
        if (!healthy) {
            return ServerCheckResult.Failure(
                ServerCheckFailure(ServerCheckErrorKind.NOT_FILEX, normalized),
            )
        }

        val serverInfo = try {
            client.capabilities()
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            return ServerCheckResult.Failure(classifyServerFailure(error, normalized))
        }
        return ServerCheckResult.Success(
            serverUrl = normalized,
            serverInfo = serverInfo,
            oldServerWarning = isReleaseBefore062(serverInfo.release),
        )
    }

    suspend fun startBrowserSignIn(serverUrl: String): String {
        val normalized = FilexClient.normalizeBaseUrl(serverUrl)
        val attempt = PkceAttempt.generate()
        settingsStore.setPendingAuth(
            PendingAuth(
                state = attempt.state,
                verifier = attempt.verifier,
                serverUrl = normalized,
                createdAt = nowMillis(),
            ),
        )
        return attempt.loginUrl(normalized)
    }

    suspend fun completeBrowserSignIn(state: String, code: String): AuthResult {
        val pending = settingsStore.pendingAuth.first() ?: return AuthResult.StateMismatch
        if (pending.state != state) return AuthResult.StateMismatch
        if (isPendingAuthExpired(pending)) {
            settingsStore.setPendingAuth(null)
            return AuthResult.AttemptExpired
        }

        return try {
            val token = apiFactory(pending.serverUrl) { null }
                .exchangeDesktopCode(state = state, code = code.trim(), verifier = pending.verifier)
            validateAndSaveToken(pending.serverUrl, token)
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            AuthResult.Failed(error.message)
        } finally {
            settingsStore.setPendingAuth(null)
        }
    }

    suspend fun signInWithToken(serverUrl: String, token: String): AuthResult =
        validateAndSaveToken(serverUrl, token.trim())

    private suspend fun validateAndSaveToken(serverUrl: String, token: String): AuthResult {
        if (token.isEmpty()) return AuthResult.TokenRejected
        val check = checkServer(serverUrl)
        val success = when (check) {
            is ServerCheckResult.Failure -> return AuthResult.ServerCheckFailed(check.failure)
            is ServerCheckResult.Success -> check
        }

        val client = apiFactory(success.serverUrl) { token }
        val account = try {
            client.me()
        } catch (error: CancellationException) {
            throw error
        } catch (error: UnauthorizedException) {
            return AuthResult.TokenRejected
        } catch (error: IOException) {
            return AuthResult.Failed(error.message)
        }

        val current = _authState.value
        if (current is AuthState.Reauthenticate && current.account.userId != account.userId) {
            return AuthResult.DifferentUser
        }

        settingsStore.setServerUrl(success.serverUrl)
        settingsStore.setAccount(account)
        settingsStore.setServerInfo(success.serverInfo, nowMillis())
        settingsStore.setOnboardingDone(true)
        upsertLegacyAccount(success.serverUrl, account, success.serverInfo)
        tokenStore.save(legacyAccountId, token)
        try {
            onSignedIn(client)
        } catch (error: CancellationException) {
            throw error
        } catch (error: IOException) {
            // Notification baseline setup must not turn a valid sign-in into a failure.
        }

        _serverUrl.value = success.serverUrl
        _onboardingDone.value = true
        _serverInfo.value = success.serverInfo
        _authState.value = AuthState.SignedIn(account, success.serverInfo)
        return AuthResult.Success
    }


    private suspend fun upsertLegacyAccount(serverUrl: String, account: Account, serverInfo: ServerInfo) {
        val dao = legacyAccountDaoProvider?.invoke() ?: return
        val now = nowMillis()
        val existing = dao.get(legacyAccountId)
        dao.upsert(
            AccountRow(
                id = legacyAccountId,
                serverUrl = serverUrl,
                userId = account.userId,
                email = account.email,
                username = account.username,
                locale = account.locale,
                displayName = existing?.displayName,
                serverInfoJson = encodeServerInfoJson(serverInfo),
                serverInfoFetchedAt = now,
                createdAt = existing?.createdAt?.takeIf { it > 0L } ?: now,
                lastUsedAt = now,
            ),
        )
    }

    suspend fun clearPendingAuth() {
        settingsStore.setPendingAuth(null)
    }

    fun isPendingAuthExpired(pendingAuth: PendingAuth): Boolean =
        nowMillis() - pendingAuth.createdAt >= PENDING_AUTH_TTL_MILLIS

    suspend fun signOut() {
        try {
            beforeSignOut()
        } finally {
            try {
                cancelWork()
            } finally {
                try {
                    wipeLocalData()
                } finally {
                    tokenStore.clear(legacyAccountId)
                    settingsStore.clear()
                    _serverUrl.value = null
                    _onboardingDone.value = false
                    _serverInfo.value = null
                    _authState.value = AuthState.SignedOut
                }
            }
        }
    }

    private fun classifyServerFailure(error: IOException, serverUrl: String): ServerCheckFailure {
        if (error.hasCause<SSLHandshakeException>()) {
            return ServerCheckFailure(
                kind = ServerCheckErrorKind.TLS,
                serverUrl = serverUrl,
                tlsIssuer = certificateIssuer(error),
                detail = error.message,
            )
        }
        if (error is FilexApiException) {
            return ServerCheckFailure(
                kind = ServerCheckErrorKind.NOT_FILEX,
                serverUrl = serverUrl,
                detail = error.message,
            )
        }
        val unreachable = error.hasCause<UnknownHostException>() ||
            error.hasCause<ConnectException>() ||
            error.hasCause<SocketTimeoutException>() ||
            error.hasCause<NoRouteToHostException>()
        return ServerCheckFailure(
            kind = if (unreachable) ServerCheckErrorKind.UNREACHABLE else ServerCheckErrorKind.NOT_FILEX,
            serverUrl = serverUrl,
            detail = error.message,
        )
    }

    private fun certificateIssuer(error: Throwable): String? {
        var current: Throwable? = error
        while (current != null) {
            val validator = current as? CertPathValidatorException
            if (validator != null) {
                val certificate = validator.certPath?.certificates?.lastOrNull() as? X509Certificate
                return certificate?.issuerX500Principal?.name
            }
            current = current.cause
        }
        return null
    }

    private inline fun <reified T : Throwable> Throwable.hasCause(): Boolean {
        var current: Throwable? = this
        while (current != null) {
            if (current is T) return true
            current = current.cause
        }
        return false
    }

    companion object {
        const val PENDING_AUTH_TTL_MILLIS: Long = 10L * 60L * 1000L

        fun isReleaseBefore062(release: String): Boolean {
            val parts = release.removePrefix("v")
                .split('.')
                .map { part -> part.takeWhile { it.isDigit() }.toIntOrNull() }
            val major = parts.getOrNull(0) ?: return false
            val minor = parts.getOrNull(1) ?: 0
            return major == 0 && minor < 62
        }
    }
}
