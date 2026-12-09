package io.github.mgarmash.filex.nav

import androidx.navigation.NavHostController
import io.github.mgarmash.filex.model.AccountId

/** Opens a folder with the complete Files-tab server subtree behind it. */
fun NavHostController.openFolderInFilesHierarchy(
    accountId: AccountId,
    path: String,
    selectedPath: String? = null,
    trashPath: String? = null,
) {
    navigate(Storages(accountId.value)) {
        popUpTo<Servers>()
        launchSingleTop = true
    }
    navigate(
        Folder(
            accountId = accountId.value,
            path = path,
            selectedPath = selectedPath,
            trashPath = trashPath,
        ),
    )
}

/**
 * Replaces the current server-scoped subtree with the target account's own
 * remembered location, or its storage list when no safe location is remembered.
 */
fun NavHostController.replaceServerSubtreeWithAccount(
    accountId: AccountId,
    serverLocations: Map<AccountId, String?>,
) {
    val destinations = accountSwitchDestinations(accountId, serverLocations)
    navigate(Storages(accountId.value)) {
        popUpTo<Servers>()
        launchSingleTop = true
    }
    (destinations.getOrNull(1) as? Folder)?.let(::navigate)
}
