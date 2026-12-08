package io.github.mgarmash.filex.work

import io.github.mgarmash.filex.api.FilexApi
import io.github.mgarmash.filex.api.FilexClient
import io.github.mgarmash.filex.api.upload.Uploader
import io.github.mgarmash.filex.data.db.AccountDao
import io.github.mgarmash.filex.data.secure.TokenStore
import io.github.mgarmash.filex.data.settings.SettingsStore
import io.github.mgarmash.filex.model.AccountId
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient

data class ServerConnection(
    val accountId: AccountId,
    val api: FilexApi,
    val uploader: Uploader,
    val baseUrl: String,
)

interface ServerConnectionProvider {
    suspend fun connection(accountId: AccountId): ServerConnection?
}

private data class ConnectionKey(
    val accountId: AccountId,
    val baseUrl: String,
    val debugLogging: Boolean,
)

/**
 * Lazily creates account-owned FilexClient/Uploader pairs. Cached instances are keyed by
 * account identity, normalized server URL and diagnostics logging, so switching the active
 * account never mutates another account's in-flight connection.
 */
class AccountConnectionProvider(
    private val accountDaoProvider: () -> AccountDao,
    private val tokenStore: TokenStore,
    private val settingsStore: SettingsStore,
    private val okHttp: OkHttpClient,
    private val userAgent: String,
    private val debugBuild: Boolean,
    private val onUnauthorized: (AccountId) -> Unit,
    private val logger: (String) -> Unit = {},
) : ServerConnectionProvider {
    private val cache = mutableMapOf<ConnectionKey, ServerConnection>()

    override suspend fun connection(accountId: AccountId): ServerConnection? {
        val account = accountDaoProvider().get(accountId) ?: return null
        val baseUrl = FilexClient.normalizeBaseUrl(account.serverUrl)
        val debugLogging = debugBuild && settingsStore.diagnosticsHttpLogging.first()
        val key = ConnectionKey(accountId, baseUrl, debugLogging)
        synchronized(this) {
            cache[key]?.let { return it }
            val tokenProvider: () -> String? = {
                runBlocking { tokenStore.read(accountId) }
            }
            val api = FilexClient(
                FilexClient.Config(
                    baseUrl = baseUrl,
                    tokenProvider = tokenProvider,
                    userAgent = userAgent,
                    okHttp = okHttp,
                    debugLogging = debugLogging,
                    logger = logger,
                    onUnauthorized = { onUnauthorized(accountId) },
                ),
            )
            return ServerConnection(accountId, api, Uploader(api, baseUrl), baseUrl).also {
                cache[key] = it
            }
        }
    }
}
