package io.github.mgarmash.filex.model

enum class EntryType { FILE, DIR }

data class RemoteEntry(
    val path: RemotePath,
    val type: EntryType,
    val size: Long,
    /** Unix milliseconds; 0 means unknown. */
    val lastModified: Long,
    /** Server catalogue id; 0 means not catalogued. */
    val nodeId: Long,
    val mimeType: String?,
    /** Server-relative, already signed thumbnail URL. */
    val thumbUrl: String?,
)

data class ServerInfo(
    val release: String,
    val version: String,
    val chunkSize: Long,
    val maxUploadSize: Long,
    val shareMaxTtlDays: Int?,
    val searchEnabled: Boolean,
)

data class Account(
    val userId: Long,
    val email: String,
    val username: String,
    val locale: String?,
)
