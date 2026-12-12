package io.github.mgarmash.filex.ui.preview

import io.github.mgarmash.filex.open.FilePreviewKind
import io.github.mgarmash.filex.open.FilePreviewSupport
import io.github.mgarmash.filex.open.OpenFileMimeTypes
import io.github.mgarmash.filex.open.OpenFilePaths
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

sealed interface FilePreviewLoadState {
    data object Loading : FilePreviewLoadState
    data object Missing : FilePreviewLoadState
    data object Unsupported : FilePreviewLoadState
    data object ReadError : FilePreviewLoadState
    data class Ready(
        val kind: FilePreviewKind,
        val sizeBytes: Long,
        val maxBytes: Long,
        val text: TextPreviewContent?,
    ) : FilePreviewLoadState {
        val tooLarge: Boolean
            get() = sizeBytes > maxBytes
    }
}

object FilePreviewLoader {
    suspend fun load(
        file: File,
        mimeType: String?,
        cacheDir: File,
        filesDir: File,
    ): FilePreviewLoadState = withContext(Dispatchers.IO) {
        if (!OpenFilePaths.isSupportedOpenPath(cacheDir, filesDir, file) || !file.isFile) {
            return@withContext FilePreviewLoadState.Missing
        }
        val resolvedMime = OpenFileMimeTypes.resolve(mimeType, file.name).value
        val kind = FilePreviewSupport.kind(file.name, resolvedMime) ?: return@withContext FilePreviewLoadState.Unsupported
        val sizeBytes = file.length()
        val maxBytes = FilePreviewSupport.maxBytes(kind)
        if (sizeBytes > maxBytes) {
            return@withContext FilePreviewLoadState.Ready(
                kind = kind,
                sizeBytes = sizeBytes,
                maxBytes = maxBytes,
                text = null,
            )
        }
        if (kind == FilePreviewKind.IMAGE || kind == FilePreviewKind.PDF) {
            return@withContext FilePreviewLoadState.Ready(
                kind = kind,
                sizeBytes = sizeBytes,
                maxBytes = maxBytes,
                text = null,
            )
        }
        val source = runCatching { file.readText(Charsets.UTF_8) }.getOrNull()
            ?: return@withContext FilePreviewLoadState.ReadError
        FilePreviewLoadState.Ready(
            kind = kind,
            sizeBytes = sizeBytes,
            maxBytes = maxBytes,
            text = TextPreviewFormatter.prepare(source, resolvedMime),
        )
    }
}
