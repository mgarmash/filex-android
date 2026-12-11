package io.github.mgarmash.filex.nav

import androidx.navigation.NavHostController
import io.github.mgarmash.filex.model.AccountId

/**
 * Opens the multi-account Files root, replacing the current back stack so the
 * root shape does not depend on where the action started.
 */
fun NavHostController.openServersHome() {
    replaceBackStackWith(listOf(Servers))
}

/**
 * Opens a folder with the complete Files-tab hierarchy behind it. The Servers
 * root is present only while several accounts exist; a single-account install
 * starts directly at that account's storage list.
 */
fun NavHostController.openFolderInFilesHierarchy(
    accountId: AccountId,
    path: String,
    selectedPath: String? = null,
    trashPath: String? = null,
    includeServersRoot: Boolean,
) {
    replaceBackStackWith(
        folderHierarchyDestinations(
            accountId = accountId,
            path = path,
            selectedPath = selectedPath,
            trashPath = trashPath,
            includeServersRoot = includeServersRoot,
        ),
    )
}

/**
 * Returns the trailing contiguous folder chain for [accountId]. Older entries
 * for another account are stale navigation history, not part of the visible
 * Files hierarchy.
 */
internal fun folderChainForAccount(
    folders: List<Folder>,
    accountId: AccountId,
): List<Folder> = folders.asReversed()
    .takeWhile { it.accountId == accountId.value && isValidRememberedServerPath(it.path) }
    .asReversed()

/**
 * Updates the visible folder chain after [folder] becomes current. Reaching an
 * entry already in the chain means navigation went back to it; forward pushes
 * append instead.
 */
internal fun folderChainAfterArrival(
    folders: List<Folder>,
    folder: Folder,
): List<Folder> {
    val existingIndex = folders.indexOfLast { it == folder }
    return if (existingIndex >= 0) folders.take(existingIndex + 1) else folders + folder
}

/** Opens a preserved chain of folder destinations in the current Files root shape. */
fun NavHostController.openFolderChainInFilesHierarchy(
    accountId: AccountId,
    folders: List<Folder>,
    includeServersRoot: Boolean,
) {
    replaceBackStackWith(
        buildList {
            if (includeServersRoot) add(Servers)
            add(Storages(accountId.value))
            addAll(folders)
        },
    )
}

/** Opens the account's storage list in the current Files root shape. */
fun NavHostController.openStorageListInFilesHierarchy(
    accountId: AccountId,
    includeServersRoot: Boolean,
) {
    replaceBackStackWith(storageListHierarchyDestinations(accountId, includeServersRoot))
}

/**
 * Opens the account's own remembered server location, or its storage list when
 * no safe location is remembered.
 */
fun NavHostController.openServerLocation(
    accountId: AccountId,
    serverLocations: Map<AccountId, String?>,
    includeServersRoot: Boolean,
) {
    replaceBackStackWith(
        serverLocationDestinations(
            accountId = accountId,
            serverLocations = serverLocations,
            includeServersRoot = includeServersRoot,
        ),
    )
}

private fun folderHierarchyDestinations(
    accountId: AccountId,
    path: String,
    selectedPath: String? = null,
    trashPath: String? = null,
    includeServersRoot: Boolean,
): List<Any> = buildList {
    if (includeServersRoot) add(Servers)
    add(Storages(accountId.value))
    add(
        Folder(
            accountId = accountId.value,
            path = path,
            selectedPath = selectedPath,
            trashPath = trashPath,
        ),
    )
}

private fun storageListHierarchyDestinations(
    accountId: AccountId,
    includeServersRoot: Boolean,
): List<Any> = buildList {
    if (includeServersRoot) add(Servers)
    add(Storages(accountId.value))
}

private fun NavHostController.replaceBackStackWith(destinations: List<Any>) {
    val first = destinations.firstOrNull() ?: return
    navigate(first) {
        popUpTo(graph.id)
        launchSingleTop = true
    }
    destinations.drop(1).forEach(::navigate)
}
