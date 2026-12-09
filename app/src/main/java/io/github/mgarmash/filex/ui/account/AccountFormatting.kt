package io.github.mgarmash.filex.ui.account

import io.github.mgarmash.filex.model.ServerAccount
import java.net.URI

fun ServerAccount.hostLabel(): String = runCatching {
    URI(serverUrl).host?.takeUnless { it.isBlank() } ?: serverUrl
}.getOrDefault(serverUrl)

fun ServerAccount.displayLabel(): String =
    displayName?.takeUnless { it.isBlank() } ?: hostLabel()

fun ServerAccount.userLabel(): String =
    if (email.isNotBlank()) email else username
