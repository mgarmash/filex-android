package io.github.mgarmash.filex.nav

import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.RemotePath

fun isValidRememberedServerPath(path: String): Boolean =
    runCatching { RemotePath.parse(path) }.isSuccess

/**
 * Pure server-scoped destination calculation. Entering a server always starts
 * at that account's storage list and may restore only that same account's
 * remembered folder; paths from any other account are invisible here. The
 * Servers root is included only in the multi-account Files shape.
 */
fun serverLocationDestinations(
    accountId: AccountId,
    serverLocations: Map<AccountId, String?>,
    includeServersRoot: Boolean,
): List<Any> {
    val rememberedPath = serverLocations[accountId]
    return buildList {
        if (includeServersRoot) add(Servers)
        add(Storages(accountId.value))
        if (rememberedPath != null && isValidRememberedServerPath(rememberedPath)) {
            add(Folder(accountId = accountId.value, path = rememberedPath))
        }
    }
}
