package io.github.mgarmash.filex.nav

import kotlinx.serialization.Serializable

@Serializable
data class Onboarding(val reauth: Boolean = false)

@Serializable
data object Storages

@Serializable
data class Folder(
    val path: String,
    val selectedPath: String? = null,
    val trashPath: String? = null,
)

@Serializable
data object Offline

@Serializable
data class PinDetail(val id: Long)

@Serializable
data object Transfers

@Serializable
data object Shares

@Serializable
data object Notifications

@Serializable
data object Settings

@Serializable
data object NotificationSettings

@Serializable
data object Diagnostics

@Serializable
data object Licenses

@Serializable
data object About

@Serializable
data object More

@Serializable
data object Account
