package io.github.mgarmash.filex.update

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import okhttp3.HttpUrl
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request

class GitHubApiException(
    val status: Int,
    message: String,
) : IOException(message)

class GitHubReleasesClient(
    okHttp: OkHttpClient,
    private val userAgent: String,
    private val apiBaseUrl: HttpUrl = "https://api.github.com/".toHttpUrl(),
) {
    private val http = okHttp.newBuilder().build()
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun listReleases(): List<ReleaseInfo> = withContext(Dispatchers.IO) {
        val url = apiBaseUrl.newBuilder()
            .addPathSegments("repos/mgarmash/filex-android/releases")
            .addQueryParameter("per_page", RELEASES_PAGE_SIZE.toString())
            .build()
        val request = requestBuilder(url)
            .header("Accept", "application/vnd.github+json")
            .build()
        http.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw GitHubApiException(response.code, "GitHub releases request failed with HTTP ${response.code}")
            }
            val body = response.body.string()
            try {
                json.decodeFromString<List<ReleaseDto>>(body).mapNotNull { it.toReleaseInfo() }
            } catch (error: SerializationException) {
                throw IOException("GitHub releases response is malformed", error)
            }
        }
    }

    suspend fun downloadAsset(asset: ReleaseAsset, sink: suspend (InputStream) -> Unit) {
        withContext(Dispatchers.IO) {
            val url = asset.apiUrl.toHttpUrlOrNullSafe()
                ?: throw IOException("GitHub asset URL is invalid")
            if (url.scheme != apiBaseUrl.scheme || url.host != apiBaseUrl.host) {
                throw IOException("GitHub asset URL is outside the configured GitHub API host")
            }
            val request = requestBuilder(url)
                .header("Accept", "application/octet-stream")
                .build()
            http.newCall(request).execute().use { response ->
                if (!response.isSuccessful) {
                    throw GitHubApiException(response.code, "GitHub asset download failed with HTTP ${response.code}")
                }
                val stream = response.body.byteStream()
                try {
                    sink(stream)
                } finally {
                    stream.close()
                }
            }
        }
    }

    suspend fun downloadAssetText(asset: ReleaseAsset): String {
        val output = ByteArrayOutputStream()
        downloadAsset(asset) { input ->
            val buffer = ByteArray(TEXT_DOWNLOAD_BUFFER_BYTES)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (output.size() + read > MAX_TEXT_ASSET_BYTES) throw IOException("GitHub text asset is too large")
                output.write(buffer, 0, read)
            }
        }
        return output.toString(Charsets.UTF_8.name())
    }

    private fun requestBuilder(url: HttpUrl): Request.Builder = Request.Builder()
        .url(url)
        .header("User-Agent", userAgent)
        .header("X-GitHub-Api-Version", GITHUB_API_VERSION)

    private fun String.toHttpUrlOrNullSafe(): HttpUrl? = runCatching { toHttpUrl() }.getOrNull()

    @Serializable
    private data class ReleaseDto(
        @SerialName("tag_name") val tagName: String? = null,
        val prerelease: Boolean = false,
        val draft: Boolean = false,
        @SerialName("html_url") val htmlUrl: String? = null,
        val assets: List<AssetDto> = emptyList(),
    ) {
        fun toReleaseInfo(): ReleaseInfo? {
            val tag = tagName?.takeUnless { it.isBlank() } ?: return null
            return ReleaseInfo(
                tag = tag,
                prerelease = prerelease,
                draft = draft,
                htmlUrl = htmlUrl,
                assets = assets.mapNotNull { it.toReleaseAsset() },
            )
        }
    }

    @Serializable
    private data class AssetDto(
        val id: Long = 0L,
        val name: String? = null,
        val url: String? = null,
        val size: Long = 0L,
    ) {
        fun toReleaseAsset(): ReleaseAsset? {
            val assetName = name?.takeUnless { it.isBlank() } ?: return null
            val apiUrl = url?.takeUnless { it.isBlank() } ?: return null
            return ReleaseAsset(id = id, name = assetName, apiUrl = apiUrl, size = size)
        }
    }

    companion object {
        private const val RELEASES_PAGE_SIZE = 20
        private const val TEXT_DOWNLOAD_BUFFER_BYTES = 8 * 1024
        private const val MAX_TEXT_ASSET_BYTES = 64 * 1024
        private const val GITHUB_API_VERSION = "2022-11-28"
    }
}
