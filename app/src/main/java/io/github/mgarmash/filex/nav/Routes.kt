package io.github.mgarmash.filex.nav

import kotlinx.serialization.Serializable

@Serializable
data class Onboarding(val reauth: Boolean = false, val accountId: String? = null)

@Serializable
data object FilesBootstrap

@Serializable
data class Storages(val accountId: String)

@Serializable
data class Folder(
    val accountId: String,
    val path: String,
    val selectedPath: String? = null,
    val trashPath: String? = null,
)

@Serializable
data object Offline

@Serializable
data class PinDetail(val accountId: String, val id: Long)

@Serializable
data object Transfers

@Serializable
data class Shares(val accountId: String)

@Serializable
data class Notifications(val accountId: String)

@Serializable
data object Settings

@Serializable
data class NotificationSettings(val accountId: String? = null)

@Serializable
data object Diagnostics

@Serializable
data object Licenses

@Serializable
data object About

@Serializable
data object More

@Serializable
data object AccountList

@Serializable
data class AccountDetail(val accountId: String)

@Serializable
data object AddAccount
