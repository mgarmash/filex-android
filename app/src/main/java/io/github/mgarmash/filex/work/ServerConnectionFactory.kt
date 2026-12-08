package io.github.mgarmash.filex.work

import io.github.mgarmash.filex.api.FilexApi
import io.github.mgarmash.filex.api.FilexClient
import io.github.mgarmash.filex.api.upload.Uploader
import io.github.mgarmash.filex.data.settings.SettingsStore
import kotlinx.coroutines.flow.first
import okhttp3.OkHttpClient

data class ServerConnection(
    val api: FilexApi,
    val uploader: Uploader,
    val baseUrl: String,
)

interface ServerConnectionProvider {
    suspend fun current(): ServerConnection?
}

/** Lazily creates the one-account FilexClient and Uploader for the currently stored server URL. */
class ServerConnectionFactory(
    private val settingsStore: SettingsStore,
    private val tokenProvider: () -> String?,
    private val okHttp: OkHttpClient,
    private val userAgent: String,
    private val debugBuild: Boolean,
    private val logger: (String) -> Unit = {},
) : ServerConnectionProvider {
    private var cachedBaseUrl: String? = null
    private var cached: ServerConnection? = null
    private var cachedDebugLogging: Boolean? = null

    override suspend fun current(): ServerConnection? {
        val raw = settingsStore.serverUrl.first() ?: return null
        val baseUrl = FilexClient.normalizeBaseUrl(raw)
        val debugLogging = debugBuild && settingsStore.diagnosticsHttpLogging.first()
        synchronized(this) {
            val existing = cached
            if (existing != null && cachedBaseUrl == baseUrl && cachedDebugLogging == debugLogging) return existing
            val api = FilexClient(
                FilexClient.Config(
                    baseUrl = baseUrl,
                    tokenProvider = tokenProvider,
                    userAgent = userAgent,
                    okHttp = okHttp,
                    debugLogging = debugLogging,
                    logger = logger,
                ),
            )
            return ServerConnection(api, Uploader(api, baseUrl), baseUrl).also {
                cachedBaseUrl = baseUrl
                cachedDebugLogging = debugLogging
                cached = it
            }
        }
    }
}
