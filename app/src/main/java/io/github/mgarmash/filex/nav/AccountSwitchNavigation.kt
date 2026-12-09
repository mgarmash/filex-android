package io.github.mgarmash.filex.nav

import io.github.mgarmash.filex.model.AccountId

/**
 * Pure server-scoped switch target calculation. A switch always starts at the
 * target account's storage list and may restore only that same account's
 * remembered folder; paths from any other account are invisible here.
 */
fun accountSwitchDestinations(
    accountId: AccountId,
    serverLocations: Map<AccountId, String?>,
): List<Any> {
    val rememberedPath = serverLocations[accountId]
    return buildList {
        add(Storages(accountId.value))
        if (rememberedPath != null) {
            add(Folder(accountId = accountId.value, path = rememberedPath))
        }
    }
}
