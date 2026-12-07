package io.github.mgarmash.filex.model

data class ServerInfo(
    val release: String,
    val version: String,
    val chunkSize: Long,
    val maxUploadSize: Long,
    val shareMaxTtlDays: Int?,
    val searchEnabled: Boolean,
)
