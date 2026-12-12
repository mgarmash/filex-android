package io.github.mgarmash.filex.nav

import kotlinx.serialization.Serializable

@Serializable
data class Onboarding(val reauth: Boolean = false, val accountId: String? = null)

@Serializable
data object Servers

@Serializable
data class Storages(val accountId: String)

@Serializable
data class FilePreview(
    val filePath: String,
    val mimeType: String? = null,
)

@Serializable
data class Folder(
    val accountId: String,
    val path: String,
    val selectedPath: String? = null,
    val trashPath: String? = null,
)

@Serializable
data object Favorites

@Serializable
data class PinDetail(val accountId: String, val id: Long)

@Serializable
data object Transfers

@Serializable
data class MediaViewer(
    val accountId: String,
    val path: String,
    val mimeType: String? = null,
    val size: Long = 0L,
    val lastModified: Long = 0L,
)

@Serializable
data class Shares(val accountId: String)

@Serializable
data class Notifications(val accountId: String)

@Serializable
data class Settings(val section: String? = null)

const val SETTINGS_SECTION_UPDATES = "updates"

@Serializable
data class NotificationSettings(val accountId: String)

@Serializable
data object Diagnostics

@Serializable
data object Licenses

@Serializable
data object About

@Serializable
data object More

@Serializable
data class AccountDetail(val accountId: String)

@Serializable
data object AddAccount
