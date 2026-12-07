// Portions ported from BRF-Tech/filex v0.62.1 backend/internal/cliclient/api.go (MIT)
package io.github.mgarmash.filex.api

import io.github.mgarmash.filex.api.dto.CapabilitiesDto
import io.github.mgarmash.filex.api.dto.ChangesDto
import io.github.mgarmash.filex.api.dto.DeleteItem
import io.github.mgarmash.filex.api.dto.DeleteRequest
import io.github.mgarmash.filex.api.dto.DesktopExchangeRequest
import io.github.mgarmash.filex.api.dto.HealthDto
import io.github.mgarmash.filex.api.dto.ListingDto
import io.github.mgarmash.filex.api.dto.MeDto
import io.github.mgarmash.filex.api.dto.MkdirRequest
import io.github.mgarmash.filex.api.dto.PasswordLoginRequest
import io.github.mgarmash.filex.api.dto.PasswordLoginResponse
import io.github.mgarmash.filex.api.dto.TokenResponse
import io.github.mgarmash.filex.api.dto.filexJson
import io.github.mgarmash.filex.model.Account
import io.github.mgarmash.filex.model.EntryType
import io.github.mgarmash.filex.model.RemoteEntry
import io.github.mgarmash.filex.model.RemotePath
import io.github.mgarmash.filex.model.ServerInfo
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okhttp3.Response
import okhttp3.ResponseBody

private const val DEFAULT_CHUNK_SIZE = 8L * 1024L * 1024L
private const val ERROR_BODY_LIMIT = 4096
private const val DOWNLOAD_CHUNK_SIZE = 64 * 1024
private const val SKIP_AUTH_HEADER = "X-Filex-Skip-Auth"
private val JSON_MEDIA_TYPE: MediaType = "application/json; charset=utf-8".toMediaType()

class FilexClient(config: Config) : FilexApi {
    data class Config(
        val baseUrl: String,
        val tokenProvider: () -> String?,
        val userAgent: String,
        val okHttp: OkHttpClient,
        val debugLogging: Boolean = false,
        val logger: (String) -> Unit = {},
    ) {
        init {
            require(userAgent.isNotBlank()) { "userAgent must not be blank" }
            normalizeBaseUrl(baseUrl)
        }
    }

    private val baseUrl = normalizeBaseUrl(config.baseUrl)
    private val http: OkHttpClient = config.okHttp.newBuilder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .callTimeout(0, TimeUnit.SECONDS)
        .pingInterval(30, TimeUnit.SECONDS)
        .addInterceptor(AuthAndUserAgentInterceptor(config.tokenProvider, config.userAgent))
        .apply {
            if (config.debugLogging) {
                addInterceptor(RedactingLoggingInterceptor(config.logger))
            }
        }
        .build()

    override suspend fun health(): Boolean {
        val body = requestJson(newRequest("GET", "/healthz"))
        return decode(body, HealthDto.serializer(), "health").status == "ok"
    }

    override suspend fun capabilities(): ServerInfo {
        val body = requestJson(newRequest("GET", "/api/capabilities"))
        val dto = decode(body, CapabilitiesDto.serializer(), "capabilities")
        return ServerInfo(
            release = dto.release.orEmpty(),
            version = dto.version.orEmpty(),
            chunkSize = dto.chunk_size ?: DEFAULT_CHUNK_SIZE,
            maxUploadSize = dto.max_upload_size ?: 0L,
            shareMaxTtlDays = dto.share_max_ttl_days,
            searchEnabled = dto.search_enabled ?: false,
        )
    }

    override suspend fun me(): Account {
        val body = requestJson(newRequest("GET", "/api/auth/me"))
        val user = decode(body, MeDto.serializer(), "me").user
        return Account(
            userId = user.id,
            email = user.email,
            username = user.username,
            locale = user.locale,
        )
    }

    override suspend fun exchangeDesktopCode(state: String, code: String, verifier: String): String {
        val payload = filexJson.encodeToString(
            DesktopExchangeRequest.serializer(),
            DesktopExchangeRequest(state, code, verifier),
        )
        val body = requestJson(
            newRequest("POST", "/api/auth/desktop/exchange", body = jsonBody(payload), authenticated = false),
        )
        val token = decode(body, TokenResponse.serializer(), "desktop exchange").token
        return token?.takeUnless { it.isEmpty() }
            ?: throw IOException("filex desktop exchange answer did not contain a token")
    }

    override suspend fun passwordLogin(login: String, password: String, totp: String?): String {
        val payload = filexJson.encodeToString(
            PasswordLoginRequest.serializer(),
            PasswordLoginRequest(email = login, password = password, totp = totp),
        )
        val body = requestJson(
            newRequest("POST", "/api/auth/login", body = jsonBody(payload), authenticated = false),
        )
        val dto = decode(body, PasswordLoginResponse.serializer(), "password login")
        if (dto.handoff != null && dto.handoff !is JsonNull) {
            throw FilexApiException(
                status = 200,
                code = "handoff_unsupported",
                message = "this server requires a multi-tenant hand-off; use browser sign-in instead of password sign-in",
                body = body,
            )
        }
        return dto.token?.takeUnless { it.isEmpty() }
            ?: throw IOException("filex password login answer did not contain a token")
    }

    override suspend fun storages(): List<String> {
        val body = requestJson(
            newRequest("GET", MANAGER_PATH, query = listOf("action" to "index")),
        )
        return decode(body, ListingDto.serializer(), "storages").storages
    }

    override suspend fun list(dir: RemotePath): Listing {
        val body = requestJson(
            newRequest(
                "GET",
                MANAGER_PATH,
                query = listOf("action" to "index", "path" to dir.toString()),
            ),
        )
        val dto = decode(body, ListingDto.serializer(), "listing")
        val entries = dto.files.map { file ->
            val entryPath = if (file.path.isNotEmpty()) {
                RemotePath.parse(file.path)
            } else {
                dir.child(file.basename)
            }
            RemoteEntry(
                path = entryPath,
                type = when (file.type) {
                    "file" -> EntryType.FILE
                    "dir" -> EntryType.DIR
                    else -> throw IOException("listing entry ${file.basename} has unknown type \"${file.type}\"")
                },
                size = file.size,
                lastModified = file.last_modified,
                nodeId = file.id,
                mimeType = file.mime_type?.takeUnless { it.isEmpty() },
                thumbUrl = file.thumb_url?.takeUnless { it.isEmpty() },
            )
        }
        return Listing(entries = entries, readOnly = dto.read_only)
    }

    override suspend fun changes(dir: RemotePath, since: String?): ChangesResult = withContext(Dispatchers.IO) {
        val query = mutableListOf("action" to "changes", "path" to dir.toString())
        if (since != null) query += "since" to since
        val response = execute(newRequest("GET", MANAGER_PATH, query = query))
        response.use {
            if (it.code == 501) {
                return@withContext ChangesResult.Unsupported
            }
            val body = if (it.isSuccessful) it.body.string() else throw it.toApiException()
            val dto = decode(body, ChangesDto.serializer(), "changes")
            val cursor = dto.cursor?.takeUnless { cursor -> cursor.isEmpty() }
                ?: return@withContext ChangesResult.Unsupported
            if (dto.changed) ChangesResult.Changed(cursor) else ChangesResult.Unchanged(cursor)
        }
    }

    override suspend fun mkdir(path: RemotePath) {
        require(!path.isRoot) { "mkdir needs a folder path below the storage root" }
        val payload = filexJson.encodeToString(
            MkdirRequest.serializer(),
            MkdirRequest(path = path.parent().toString(), name = path.name),
        )
        requestJson(
            newRequest("POST", MANAGER_PATH, query = listOf("action" to "newfolder"), body = jsonBody(payload)),
        )
    }

    override suspend fun delete(path: RemotePath) {
        require(!path.isRoot) { "refusing to delete a storage root" }
        val payload = filexJson.encodeToString(
            DeleteRequest.serializer(),
            DeleteRequest(path = path.parent().toString(), items = listOf(DeleteItem(path.toString()))),
        )
        requestJson(
            newRequest("POST", MANAGER_PATH, query = listOf("action" to "delete"), body = jsonBody(payload)),
        )
    }

    override suspend fun download(
        path: RemotePath,
        expectedSize: Long,
        offset: Long,
        sink: (InputStream) -> Unit,
    ): DownloadResult = withContext(Dispatchers.IO) {
        require(!path.isRoot) { "download needs a file path, not a storage root" }
        require(offset >= 0) { "offset must not be negative" }
        val request = newRequest(
            "GET",
            MANAGER_PATH,
            query = listOf("action" to "download", "path" to path.toString()),
        ).newBuilder()
            .header("Range", "bytes=$offset-")
            .build()
        val response = execute(request)
        response.use {
            var declaredTotal: Long? = null
            when (it.code) {
                200 -> {
                    if (offset != 0L) {
                        throw IOException("$path: the server answered a resumed download with 200 instead of 206; nothing was written")
                    }
                    declaredTotal = it.body.contentLength().takeUnless { length -> length < 0L }
                }
                206 -> {
                    val range = parseContentRange(it.header("Content-Range"))
                        ?: throw IOException("$path: the server answered bytes=$offset- with ${it.header("Content-Range") ?: "no Content-Range"}; nothing was written")
                    if (range.start != offset || range.end != range.total - 1 || range.total <= 0) {
                        throw IOException("$path: the server answered bytes=$offset- with \"${it.header("Content-Range")}\" instead of the requested file window; nothing was written")
                    }
                    declaredTotal = range.total
                }
                416 -> {
                    val total = parseUnsatisfiedRangeTotal(it.header("Content-Range"))
                    if (total == 0L && expectedSize <= 0L) {
                        sink(ByteArrayInputStream(ByteArray(0)))
                        return@withContext DownloadResult(bytesWritten = 0)
                    }
                    throw it.toApiException()
                }
                else -> throw it.toApiException()
            }

            if (expectedSize >= 0 && declaredTotal != null && declaredTotal != expectedSize) {
                throw SizeMismatchException(path.toString(), expectedSize, declaredTotal)
            }
            val expectedBodyBytes = when {
                expectedSize >= 0 -> expectedSize - offset
                declaredTotal != null -> declaredTotal - offset
                else -> null
            }
            if (expectedBodyBytes != null && expectedBodyBytes < 0) {
                throw IOException("$path: resume offset $offset is beyond the file size")
            }

            val input = CountingChunkedInputStream(it.body.byteStream())
            sink(input)
            val written = input.count
            if (expectedBodyBytes != null && written != expectedBodyBytes) {
                val expectedTotal = if (expectedSize >= 0) expectedSize else declaredTotal ?: expectedBodyBytes
                throw SizeMismatchException(path.toString(), expectedTotal, offset + written)
            }
            DownloadResult(bytesWritten = written)
        }
    }

    private fun newRequest(
        method: String,
        path: String,
        query: List<Pair<String, String>> = emptyList(),
        body: RequestBody? = null,
        authenticated: Boolean = true,
    ): Request {
        val base = (baseUrl + path).toHttpUrlOrNull()
            ?: throw IllegalArgumentException("invalid filex endpoint URL for $path")
        val urlBuilder = base.newBuilder()
        for ((name, value) in query) {
            urlBuilder.addQueryParameter(name, value)
        }
        val builder = Request.Builder()
            .url(urlBuilder.build())
            .method(method, body)
        if (!authenticated) {
            builder.header(SKIP_AUTH_HEADER, "1")
        }
        return builder.build()
    }

    private suspend fun execute(request: Request): Response = withContext(Dispatchers.IO) {
        val call = http.newCall(request)
        val completion = currentCoroutineContext().job.invokeOnCompletion { cause ->
            if (cause is kotlinx.coroutines.CancellationException) call.cancel()
        }
        try {
            call.execute()
        } finally {
            completion.dispose()
        }
    }

    private suspend fun requestJson(request: Request): String = withContext(Dispatchers.IO) {
        val response = execute(request)
        response.use {
            if (!it.isSuccessful) throw it.toApiException()
            it.body.string()
        }
    }

    private fun <T> decode(body: String, serializer: KSerializer<T>, what: String): T {
        try {
            return filexJson.decodeFromString(serializer, body)
        } catch (error: SerializationException) {
            throw IOException("parse $what: ${error.message}", error)
        }
    }

    private fun jsonBody(payload: String): RequestBody = payload.toRequestBody(JSON_MEDIA_TYPE)

    private class AuthAndUserAgentInterceptor(
        private val tokenProvider: () -> String?,
        private val userAgent: String,
    ) : Interceptor {
        override fun intercept(chain: Interceptor.Chain): Response {
            val original = chain.request()
            val authenticated = original.header(SKIP_AUTH_HEADER) == null
            val builder = original.newBuilder()
                .removeHeader(SKIP_AUTH_HEADER)
                .header("User-Agent", userAgent)
            if (authenticated && original.header("Authorization") == null) {
                tokenProvider()?.takeUnless { it.isEmpty() }?.let { token ->
                    builder.header("Authorization", "Bearer $token")
                }
            }
            return chain.proceed(builder.build())
        }
    }

    companion object {
        private const val MANAGER_PATH = "/api/files/manager"

        /** Normalises a server URL: adds https://, requires http(s), keeps a path prefix, drops trailing slashes. */
        fun normalizeBaseUrl(raw: String): String {
            var value = raw.trim()
            require(value.isNotEmpty()) { "server URL must not be empty" }
            if (!value.contains("://")) value = "https://$value"
            val parsed = value.toHttpUrlOrNull() ?: throw IllegalArgumentException("invalid server URL: $raw")
            require(parsed.scheme == "http" || parsed.scheme == "https") { "server URL must use http or https" }
            require(parsed.query == null) { "server URL must not contain a query" }
            require(parsed.fragment == null) { "server URL must not contain a fragment" }
            val path = parsed.encodedPath.trimEnd('/').ifEmpty { "/" }
            var normalized = parsed.newBuilder()
                .encodedPath(path)
                .build()
                .toString()
            while (normalized.endsWith('/')) normalized = normalized.dropLast(1)
            return normalized
        }
    }
}

private data class ContentRange(val start: Long, val end: Long, val total: Long)

private fun parseContentRange(value: String?): ContentRange? {
    val spec = value?.trim()?.takeIf { it.startsWith("bytes ") }?.substringAfter("bytes ") ?: return null
    val span = spec.substringBefore('/', missingDelimiterValue = "")
    val totalText = spec.substringAfter('/', missingDelimiterValue = "")
    if (span.isEmpty() || totalText.isEmpty()) return null
    val startText = span.substringBefore('-', missingDelimiterValue = "")
    val endText = span.substringAfter('-', missingDelimiterValue = "")
    val start = startText.trim().toLongOrNull() ?: return null
    val end = endText.trim().toLongOrNull() ?: return null
    val total = totalText.trim().toLongOrNull() ?: return null
    return ContentRange(start, end, total)
}

private fun parseUnsatisfiedRangeTotal(value: String?): Long? {
    val total = value?.trim()?.takeIf { it.startsWith("bytes */") }?.substringAfter("bytes */") ?: return null
    return total.trim().toLongOrNull()?.takeUnless { it < 0 }
}

internal class CountingChunkedInputStream(
    private val delegate: InputStream,
) : InputStream() {
    var count: Long = 0
        private set

    override fun read(): Int {
        val value = delegate.read()
        if (value >= 0) count++
        return value
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        val read = delegate.read(buffer, offset, minOf(length, DOWNLOAD_CHUNK_SIZE))
        if (read > 0) count += read
        return read
    }

    override fun close() {
        delegate.close()
    }
}

private data class ErrorDetails(val code: String, val message: String, val totpRequired: Boolean, val captchaRequired: Boolean)

private fun parseErrorDetails(body: String): ErrorDetails {
    val json = runCatching { filexJson.parseToJsonElement(body) }.getOrNull() as? JsonObject
    val error = stringField(json?.get("error"))
    val codeField = stringField(json?.get("code"))
    val messageField = stringField(json?.get("message"))
    val clippedBody = body.trim().let { if (it.length > 200) it.substring(0, 200) else it }
    return ErrorDetails(
        code = error ?: codeField ?: "",
        message = messageField ?: error ?: clippedBody,
        totpRequired = (json?.get("totp_required") as? JsonPrimitive)?.booleanOrNull == true,
        captchaRequired = hasNonEmptyCaptcha(json?.get("captcha")),
    )
}

private fun stringField(element: JsonElement?): String? =
    (element as? JsonPrimitive)?.takeIf { it.isString }?.content?.takeUnless { it.isEmpty() }

private fun hasNonEmptyCaptcha(element: JsonElement?): Boolean = when (element) {
    null, JsonNull -> false
    is JsonPrimitive -> element.content.isNotEmpty()
    is JsonObject -> element.isNotEmpty()
    is JsonArray -> element.isNotEmpty()
}

private fun apiException(status: Int, body: String): FilexApiException {
    val details = parseErrorDetails(body)
    return when {
        details.totpRequired -> TotpRequiredException(status, details.code, details.message, body)
        details.captchaRequired -> CaptchaRequiredException(status, details.code, details.message, body)
        status == 401 -> UnauthorizedException(status, details.code, details.message, body)
        status == 404 -> NotFoundException(status, details.code, details.message, body)
        status == 412 -> PreconditionFailedException(status, details.code, details.message, body)
        else -> FilexApiException(status, details.code, details.message, body)
    }
}

private fun Response.toApiException(): FilexApiException {
    val body = body.readBoundedString(ERROR_BODY_LIMIT)
    val base = apiException(code, body)
    if (code != 202) return base
    return FilexApiException(
        status = base.status,
        code = base.code,
        message = "the server is still preparing this file and sent a status report instead of it (${base.message}); nothing was written",
        body = base.body,
    )
}

private fun ResponseBody.readBoundedString(limit: Int): String {
    val output = ByteArrayOutputStream()
    val buffer = ByteArray(1024)
    while (output.size() <= limit) {
        val remaining = limit + 1 - output.size()
        if (remaining <= 0) break
        val read = byteStream().read(buffer, 0, minOf(buffer.size, remaining))
        if (read < 0) break
        output.write(buffer, 0, read)
    }
    val bytes = output.toByteArray().copyOfRange(0, minOf(output.size(), limit))
    return String(bytes, contentType()?.charset() ?: Charsets.UTF_8)
}
