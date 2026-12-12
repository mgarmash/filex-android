package io.github.mgarmash.filex.open

import io.github.mgarmash.filex.api.FilexClient
import io.github.mgarmash.filex.model.RemotePath
import java.io.File
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

enum class MediaPlaybackSource { LOCAL_FILE, RANGE_STREAM }

sealed interface MediaPlaybackChoice {
    data class Ready(
        val source: MediaPlaybackSource,
        val uri: String,
        val mimeType: String,
        val family: FileTypeFamily,
    ) : MediaPlaybackChoice

    data object Unavailable : MediaPlaybackChoice
    data object Unsupported : MediaPlaybackChoice
}

object MediaPlaybackRouting {
    fun supportsInAppPlayback(fileName: String, mimeType: String?): Boolean {
        val family = OpenFileMimeTypes.family(fileName, mimeType)
        return family == FileTypeFamily.VIDEO || family == FileTypeFamily.AUDIO
    }

    fun choosePlayback(
        path: RemotePath,
        mimeType: String?,
        localFilePath: String?,
        serverUrl: String?,
        networkAvailable: Boolean,
    ): MediaPlaybackChoice {
        val resolvedMime = OpenFileMimeTypes.resolve(mimeType, path.name).value
        val family = OpenFileMimeTypes.family(path.name, resolvedMime)
        if (family != FileTypeFamily.VIDEO && family != FileTypeFamily.AUDIO) {
            return MediaPlaybackChoice.Unsupported
        }
        if (!localFilePath.isNullOrBlank()) {
            return MediaPlaybackChoice.Ready(
                source = MediaPlaybackSource.LOCAL_FILE,
                uri = File(localFilePath).toURI().toString(),
                mimeType = resolvedMime,
                family = family,
            )
        }
        if (!networkAvailable || serverUrl.isNullOrBlank()) {
            return MediaPlaybackChoice.Unavailable
        }
        val streamUrl = runCatching { downloadUrl(serverUrl, path) }.getOrNull()
            ?: return MediaPlaybackChoice.Unavailable
        return MediaPlaybackChoice.Ready(
            source = MediaPlaybackSource.RANGE_STREAM,
            uri = streamUrl,
            mimeType = resolvedMime,
            family = family,
        )
    }

    fun downloadUrl(serverUrl: String, path: RemotePath): String {
        require(!path.isRoot) { "media playback needs a file path, not a storage root" }
        val endpoint = (FilexClient.normalizeBaseUrl(serverUrl) + MANAGER_PATH).toHttpUrlOrNull()
            ?: throw IllegalArgumentException("invalid filex endpoint URL")
        return endpoint.newBuilder()
            .addQueryParameter("action", "download")
            .addQueryParameter("path", path.toString())
            .build()
            .toString()
    }

    private const val MANAGER_PATH = "/api/files/manager"
}
