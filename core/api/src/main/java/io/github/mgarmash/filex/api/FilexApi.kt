package io.github.mgarmash.filex.api

import io.github.mgarmash.filex.model.Account
import io.github.mgarmash.filex.model.RemoteEntry
import io.github.mgarmash.filex.model.RemotePath
import io.github.mgarmash.filex.model.ServerInfo
import java.io.InputStream

/** One folder listing returned by the files manager. */
data class Listing(
    val entries: List<RemoteEntry>,
    val readOnly: Boolean,
)

sealed interface ChangesResult {
    data class Changed(val cursor: String) : ChangesResult
    data class Unchanged(val cursor: String) : ChangesResult
    data object Unsupported : ChangesResult
}

/** [bytesWritten] counts the bytes of this response body, not an earlier resumed prefix. */
data class DownloadResult(val bytesWritten: Long)

interface FilexApi {
    suspend fun health(): Boolean
    suspend fun capabilities(): ServerInfo
    suspend fun me(): Account
    suspend fun exchangeDesktopCode(state: String, code: String, verifier: String): String
    suspend fun passwordLogin(login: String, password: String, totp: String?): String

    suspend fun storages(): List<String>
    suspend fun list(dir: RemotePath): Listing
    suspend fun changes(dir: RemotePath, since: String?): ChangesResult
    suspend fun mkdir(path: RemotePath)
    suspend fun delete(path: RemotePath)

    suspend fun download(
        path: RemotePath,
        expectedSize: Long,
        offset: Long,
        sink: (InputStream) -> Unit,
    ): DownloadResult
}
