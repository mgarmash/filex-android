package io.github.mgarmash.filex.api.dto

import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

internal val filexJson: Json = Json {
    ignoreUnknownKeys = true
    explicitNulls = false
    coerceInputValues = true
}

@Serializable
internal data class HealthDto(val status: String = "")

@Serializable
internal data class CapabilitiesDto(
    val release: String? = null,
    val version: String? = null,
    val chunk_size: Long? = null,
    val max_upload_size: Long? = null,
    val share_max_ttl_days: Int? = null,
    val search_enabled: Boolean? = null,
)

@Serializable
internal data class MeDto(val user: UserDto = UserDto())

@Serializable
internal data class UserDto(
    val id: Long = 0,
    val email: String = "",
    val username: String = "",
    val locale: String? = null,
)

@Serializable
internal data class DesktopExchangeRequest(
    val state: String,
    val code: String,
    val verifier: String,
)

@Serializable
internal data class TokenResponse(val token: String? = null)

@Serializable
internal data class PasswordLoginRequest(
    val email: String,
    val password: String,
    val totp: String? = null,
)

@Serializable
internal data class PasswordLoginResponse(
    val token: String? = null,
    val handoff: JsonElement? = null,
)

@Serializable
internal data class ListingDto(
    val storages: List<String> = emptyList(),
    val read_only: Boolean = false,
    val files: List<FileNodeDto> = emptyList(),
)

@Serializable
internal data class FileNodeDto(
    val path: String = "",
    val basename: String = "",
    val type: String = "",
    val size: Long = 0,
    val last_modified: Long = 0,
    val id: Long = 0,
    val mime_type: String? = null,
    val thumb_url: String? = null,
)

@Serializable
internal data class ChangesDto(
    val cursor: String? = null,
    val changed: Boolean = false,
)

@Serializable
internal data class MkdirRequest(val path: String, val name: String)

@Serializable
internal data class DeleteRequest(val path: String, val items: List<DeleteItem>)

@Serializable
internal data class DeleteItem(val path: String)
