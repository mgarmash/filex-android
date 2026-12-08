package io.github.mgarmash.filex.push

import android.app.Activity
import android.content.Context
import io.github.mgarmash.filex.api.CaptchaRequiredException
import io.github.mgarmash.filex.api.FilexApi
import io.github.mgarmash.filex.api.PushEndpointRefusedException
import io.github.mgarmash.filex.api.PushKeysInvalidException
import io.github.mgarmash.filex.api.PushStatus
import io.github.mgarmash.filex.api.PushUnavailableException
import io.github.mgarmash.filex.api.TotpRequiredException
import io.github.mgarmash.filex.api.UnauthorizedException
import io.github.mgarmash.filex.data.db.PushRegistrationDao
import io.github.mgarmash.filex.data.db.PushRegistrationRow
import io.github.mgarmash.filex.data.settings.UnifiedPushRegistration
import io.github.mgarmash.filex.model.Account
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.LEGACY_ACCOUNT_ID
import java.io.IOException
import java.net.URI
import java.security.MessageDigest
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.coroutines.resume
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import org.unifiedpush.android.connector.UnifiedPush as AndroidUnifiedPush

interface PushSessionApi {
    suspend fun passwordLogin(login: String, password: String, totp: String?): String
    suspend fun pushStatus(session: String): PushStatus
    suspend fun pushSubscribe(session: String, endpoint: String, p256dh: String, auth: String, label: String): Long
}

class FilexPushSessionApi(private val api: FilexApi) : PushSessionApi {
    override suspend fun passwordLogin(login: String, password: String, totp: String?): String =
        api.passwordLogin(login, password, totp)

    override suspend fun pushStatus(session: String): PushStatus = api.pushStatus(session)

    override suspend fun pushSubscribe(
        session: String,
        endpoint: String,
        p256dh: String,
        auth: String,
        label: String,
    ): Long = api.pushSubscribe(session, endpoint, p256dh, auth, label)
}

interface UnifiedPushStorage {
    val registration: Flow<UnifiedPushRegistration>
    suspend fun saveRegistration(distributor: String?, endpointHash: String, deviceId: Long, registeredAt: Long)
    suspend fun setReauthRequired(value: Boolean)
    suspend fun clearRegistration()
}

class RoomUnifiedPushStorage(
    private val daoProvider: () -> PushRegistrationDao,
    private val accountId: AccountId,
) : UnifiedPushStorage {
    override val registration: Flow<UnifiedPushRegistration> = daoProvider().observe(accountId).map { row ->
        row?.let {
            UnifiedPushRegistration(
                enabled = it.enabled,
                distributor = it.distributor,
                endpointHash = it.endpointHash,
                deviceId = it.deviceId,
                registeredAt = it.registeredAt,
                reauthRequired = it.reauthRequired,
                upInstance = it.upInstance,
            )
        } ?: UnifiedPushRegistration()
    }

    override suspend fun saveRegistration(distributor: String?, endpointHash: String, deviceId: Long, registeredAt: Long) {
        daoProvider().upsert(
            PushRegistrationRow(
                accountId = accountId,
                enabled = true,
                distributor = distributor,
                endpointHash = endpointHash,
                deviceId = deviceId,
                registeredAt = registeredAt,
                reauthRequired = false,
                upInstance = UnifiedPushInstances.forAccount(accountId),
            ),
        )
    }

    override suspend fun setReauthRequired(value: Boolean) {
        val current = daoProvider().get(accountId) ?: return
        daoProvider().upsert(current.copy(reauthRequired = value))
    }

    override suspend fun clearRegistration() {
        daoProvider().delete(accountId)
    }
}


interface UnifiedPushGateway {
    fun distributors(context: Context): List<String>
    fun acknowledgedDistributor(context: Context): String?
    fun savedDistributor(context: Context): String?
    fun tryUseCurrentOrDefaultDistributor(activity: Activity, callback: (Boolean) -> Unit)
    fun register(context: Context, instance: String, vapid: String)
    fun unregister(context: Context, instance: String)
}

class AndroidUnifiedPushGateway : UnifiedPushGateway {
    override fun distributors(context: Context): List<String> = AndroidUnifiedPush.getDistributors(context)

    override fun acknowledgedDistributor(context: Context): String? = AndroidUnifiedPush.getAckDistributor(context)

    override fun savedDistributor(context: Context): String? = AndroidUnifiedPush.getSavedDistributor(context)

    override fun tryUseCurrentOrDefaultDistributor(activity: Activity, callback: (Boolean) -> Unit) {
        AndroidUnifiedPush.tryUseCurrentOrDefaultDistributor(activity, callback)
    }

    override fun register(context: Context, instance: String, vapid: String) {
        AndroidUnifiedPush.register(context = context, instance = instance, vapid = vapid)
    }

    override fun unregister(context: Context, instance: String) {
        AndroidUnifiedPush.unregister(context = context, instance = instance)
    }
}

object UnifiedPushInstances {
    const val DEFAULT_INSTANCE = "default"
    private const val ACCOUNT_PREFIX = "acct-"

    fun forAccount(accountId: AccountId): String =
        if (accountId == LEGACY_ACCOUNT_ID) DEFAULT_INSTANCE else ACCOUNT_PREFIX + accountId.value

    fun accountIdFor(instance: String): AccountId? = when {
        instance == DEFAULT_INSTANCE -> LEGACY_ACCOUNT_ID
        instance.startsWith(ACCOUNT_PREFIX) ->
            runCatching { AccountId(instance.removePrefix(ACCOUNT_PREFIX)) }.getOrNull()
        else -> null
    }
}

data class UnifiedPushEndpointData(
    val url: String,
    val p256dh: String?,
    val auth: String?,
    val temporary: Boolean,
)

enum class UnifiedPushPhase {
    IDLE,
    CHECKING_DISTRIBUTOR,
    CREDENTIALS_REQUIRED,
    SIGNING_IN,
    CHECKING_SERVER,
    WAITING_FOR_ENDPOINT,
    SUBSCRIBING,
    ERROR,
}

enum class PushRegistrationFailureReason {
    INTERNAL_ERROR,
    NETWORK,
    ACTION_REQUIRED,
    VAPID_REQUIRED,
    UNKNOWN,
}

sealed interface UnifiedPushError {
    data object NoDistributor : UnifiedPushError
    data object DistributorUnavailable : UnifiedPushError
    data object MissingAccount : UnifiedPushError
    data object TotpRequired : UnifiedPushError
    data object InvalidCredentials : UnifiedPushError
    data object CaptchaRequired : UnifiedPushError
    data object SignInFailed : UnifiedPushError
    data object ServerCheckFailed : UnifiedPushError
    data class PushUnavailable(val reason: String?) : UnifiedPushError
    data object MissingVapidKey : UnifiedPushError
    data object EndpointKeysMissing : UnifiedPushError
    data object EndpointKeysInvalid : UnifiedPushError
    data class EndpointRefused(val host: String) : UnifiedPushError
    data class RegistrationFailed(val reason: PushRegistrationFailureReason) : UnifiedPushError
    data object SubscribeFailed : UnifiedPushError
}

data class UnifiedPushControllerState(
    val registration: UnifiedPushRegistration = UnifiedPushRegistration(),
    val phase: UnifiedPushPhase = UnifiedPushPhase.IDLE,
    val login: String = "",
    val totpRequired: Boolean = false,
    val error: UnifiedPushError? = null,
)

class UnifiedPushController(
    private val accountId: AccountId,
    private val context: Context,
    private val gateway: UnifiedPushGateway,
    private val storage: UnifiedPushStorage,
    private val apiProvider: suspend () -> PushSessionApi?,
    private val accountProvider: suspend () -> Account?,
    private val enqueueNotificationPoll: () -> Unit,
    private val notifyReauthNeeded: () -> Unit,
    private val deviceLabel: () -> String,
    private val scope: CoroutineScope,
    private val nowMillis: () -> Long = System::currentTimeMillis,
) {
    private val endpointMutex = Mutex()
    private val attemptLock = Any()
    private var registrationGeneration = 0L
    private var enableJob: Job? = null
    private var credentialsJob: Job? = null
    private var pendingSession: String? = null

    private val _state = MutableStateFlow(UnifiedPushControllerState())
    val state: StateFlow<UnifiedPushControllerState> = _state.asStateFlow()

    init {
        scope.launch {
            storage.registration.collect { registration ->
                _state.update { it.copy(registration = registration) }
            }
        }
    }

    fun enable(activity: Activity) {
        if (enableJob?.isActive == true) return
        enableJob = scope.launch {
            enableInternal(activity)
        }
    }

    fun submitCredentials(password: String, totp: String?) {
        if (_state.value.phase != UnifiedPushPhase.CREDENTIALS_REQUIRED) return
        if (credentialsJob?.isActive == true) return
        credentialsJob = scope.launch {
            submitCredentialsInternal(password, totp?.trim()?.takeUnless { it.isEmpty() })
        }
    }

    fun cancelEnable() {
        invalidateRegistrationAttempt()
        enableJob?.cancel()
        credentialsJob?.cancel()
        _state.update {
            it.copy(
                phase = UnifiedPushPhase.IDLE,
                login = "",
                totpRequired = false,
                error = null,
            )
        }
    }

    fun disable() {
        scope.launch { disableInternal() }
    }

    suspend fun unregisterForSignOut() {
        disableInternal()
    }

    fun onNewEndpoint(endpoint: UnifiedPushEndpointData) {
        scope.launch { handleNewEndpoint(endpoint) }
    }

    fun onRegistrationFailed(reason: PushRegistrationFailureReason) {
        scope.launch { handleRegistrationFailed(reason) }
    }

    fun onUnregistered() {
        scope.launch { handleUnregistered() }
    }

    fun onMessage() {
        enqueueNotificationPoll()
    }

    private suspend fun enableInternal(activity: Activity) {
        invalidateRegistrationAttempt()
        credentialsJob?.cancel()
        _state.update {
            it.copy(
                phase = UnifiedPushPhase.CHECKING_DISTRIBUTOR,
                login = "",
                totpRequired = false,
                error = null,
            )
        }
        try {
            if (gateway.distributors(context).isEmpty()) {
                fail(UnifiedPushError.NoDistributor)
                return
            }
            if (!selectDistributor(activity)) {
                fail(UnifiedPushError.DistributorUnavailable)
                return
            }
            val account = accountProvider()
            val login = account?.email?.takeUnless { it.isBlank() }
                ?: account?.username?.takeUnless { it.isBlank() }
            if (login == null) {
                fail(UnifiedPushError.MissingAccount)
                return
            }
            _state.update {
                it.copy(
                    phase = UnifiedPushPhase.CREDENTIALS_REQUIRED,
                    login = login,
                    totpRequired = false,
                    error = null,
                )
            }
        } catch (error: CancellationException) {
            throw error
        } catch (error: Exception) {
            fail(UnifiedPushError.DistributorUnavailable)
        }
    }

    private suspend fun selectDistributor(activity: Activity): Boolean = suspendCancellableCoroutine { continuation ->
        try {
            gateway.tryUseCurrentOrDefaultDistributor(activity) { success ->
                if (continuation.isActive) continuation.resume(success)
            }
        } catch (error: Exception) {
            if (continuation.isActive) continuation.resume(false)
        }
    }

    private suspend fun submitCredentialsInternal(password: String, totp: String?) {
        val login = _state.value.login
        if (login.isBlank()) {
            fail(UnifiedPushError.MissingAccount)
            return
        }
        _state.update { it.copy(phase = UnifiedPushPhase.SIGNING_IN, error = null) }
        try {
            val api = apiProvider()
            if (api == null) {
                fail(UnifiedPushError.SignInFailed)
                return
            }
            val session = try {
                api.passwordLogin(login, password, totp)
            } catch (error: TotpRequiredException) {
                _state.update {
                    it.copy(
                        phase = UnifiedPushPhase.CREDENTIALS_REQUIRED,
                        totpRequired = true,
                        error = UnifiedPushError.TotpRequired,
                    )
                }
                return
            } catch (error: UnauthorizedException) {
                _state.update {
                    it.copy(
                        phase = UnifiedPushPhase.CREDENTIALS_REQUIRED,
                        error = UnifiedPushError.InvalidCredentials,
                    )
                }
                return
            } catch (error: CaptchaRequiredException) {
                fail(UnifiedPushError.CaptchaRequired)
                return
            } catch (error: IOException) {
                _state.update {
                    it.copy(
                        phase = UnifiedPushPhase.CREDENTIALS_REQUIRED,
                        error = UnifiedPushError.SignInFailed,
                    )
                }
                return
            }

            synchronized(attemptLock) {
                pendingSession = session
            }
            _state.update { it.copy(phase = UnifiedPushPhase.CHECKING_SERVER, error = null) }
            val status = api.pushStatus(session)
            if (!status.available) {
                fail(UnifiedPushError.PushUnavailable(status.reason))
                return
            }
            val vapid = status.publicKey?.trim().orEmpty()
            if (vapid.isEmpty()) {
                fail(UnifiedPushError.MissingVapidKey)
                return
            }
            _state.update { it.copy(phase = UnifiedPushPhase.WAITING_FOR_ENDPOINT, error = null) }
            gateway.register(context, UnifiedPushInstances.forAccount(accountId), vapid)
        } catch (error: CancellationException) {
            throw error
        } catch (error: PushUnavailableException) {
            fail(UnifiedPushError.PushUnavailable(error.reason))
        } catch (error: IOException) {
            fail(UnifiedPushError.ServerCheckFailed)
        } catch (error: Exception) {
            fail(UnifiedPushError.ServerCheckFailed)
        }
    }

    internal suspend fun handleNewEndpoint(endpoint: UnifiedPushEndpointData) {
        endpointMutex.withLock {
            val endpointHash = sha256Hex(endpoint.url)
            val (session, generation) = synchronized(attemptLock) {
                pendingSession to registrationGeneration
            }
            if (session == null) {
                val registration = storage.registration.first()
                if (registration.enabled && !registration.reauthRequired && registration.endpointHash != endpointHash) {
                    storage.setReauthRequired(true)
                    notifyReauthNeeded()
                }
                return
            }

            val p256dh = endpoint.p256dh?.takeUnless { it.isBlank() }
            val auth = endpoint.auth?.takeUnless { it.isBlank() }
            if (p256dh == null || auth == null) {
                fail(UnifiedPushError.EndpointKeysMissing)
                return
            }
            val api = apiProvider()
            if (api == null) {
                fail(UnifiedPushError.SignInFailed)
                return
            }
            _state.update { it.copy(phase = UnifiedPushPhase.SUBSCRIBING, error = null) }
            try {
                val deviceId = api.pushSubscribe(
                    session = session,
                    endpoint = endpoint.url,
                    p256dh = p256dh,
                    auth = auth,
                    label = deviceLabel(),
                )
                val distributor = gateway.acknowledgedDistributor(context) ?: gateway.savedDistributor(context)
                val attemptValidBeforeSave = synchronized(attemptLock) {
                    pendingSession == session && registrationGeneration == generation
                }
                if (!attemptValidBeforeSave) return
                storage.saveRegistration(
                    distributor = distributor,
                    endpointHash = endpointHash,
                    deviceId = deviceId,
                    registeredAt = nowMillis(),
                )
                val completed = synchronized(attemptLock) {
                    if (pendingSession == session && registrationGeneration == generation) {
                        pendingSession = null
                        true
                    } else {
                        false
                    }
                }
                if (!completed) {
                    storage.clearRegistration()
                    return
                }
                _state.update {
                    it.copy(
                        phase = UnifiedPushPhase.IDLE,
                        login = "",
                        totpRequired = false,
                        error = null,
                    )
                }
            } catch (error: CancellationException) {
                throw error
            } catch (error: PushEndpointRefusedException) {
                fail(UnifiedPushError.EndpointRefused(endpointHost(endpoint.url)))
            } catch (error: PushKeysInvalidException) {
                fail(UnifiedPushError.EndpointKeysInvalid)
            } catch (error: PushUnavailableException) {
                fail(UnifiedPushError.PushUnavailable(error.reason))
            } catch (error: IOException) {
                fail(UnifiedPushError.SubscribeFailed)
            }
        }
    }

    internal fun handleRegistrationFailed(reason: PushRegistrationFailureReason) {
        val hasPendingSession = synchronized(attemptLock) { pendingSession != null }
        val busy = hasPendingSession || _state.value.phase in setOf(
            UnifiedPushPhase.CHECKING_SERVER,
            UnifiedPushPhase.WAITING_FOR_ENDPOINT,
            UnifiedPushPhase.SUBSCRIBING,
        )
        if (!busy) return
        fail(UnifiedPushError.RegistrationFailed(reason))
    }

    internal suspend fun handleUnregistered() {
        invalidateRegistrationAttempt()
        storage.clearRegistration()
        _state.update {
            it.copy(
                phase = UnifiedPushPhase.IDLE,
                login = "",
                totpRequired = false,
                error = null,
            )
        }
    }

    internal suspend fun disableInternal() {
        invalidateRegistrationAttempt()
        enableJob?.cancel()
        credentialsJob?.cancel()
        runCatching { gateway.unregister(context, UnifiedPushInstances.forAccount(accountId)) }
        storage.clearRegistration()
        _state.update {
            it.copy(
                phase = UnifiedPushPhase.IDLE,
                login = "",
                totpRequired = false,
                error = null,
            )
        }
    }

    private fun fail(error: UnifiedPushError) {
        invalidateRegistrationAttempt()
        _state.update {
            it.copy(
                phase = UnifiedPushPhase.ERROR,
                error = error,
            )
        }
    }

    private fun invalidateRegistrationAttempt() {
        synchronized(attemptLock) {
            registrationGeneration++
            pendingSession = null
        }
    }

    companion object {
        fun sha256Hex(value: String): String {
            val digest = MessageDigest.getInstance("SHA-256").digest(value.toByteArray(Charsets.UTF_8))
            return digest.joinToString(separator = "") { byte -> "%02x".format(byte) }
        }

        fun endpointHost(endpoint: String): String {
            val uriHost = runCatching { URI(endpoint).host }.getOrNull()
            if (!uriHost.isNullOrBlank()) return uriHost
            return endpoint.substringAfter("://", endpoint)
                .substringBefore('/')
                .substringBefore(':')
                .ifBlank { endpoint }
        }
    }
}
