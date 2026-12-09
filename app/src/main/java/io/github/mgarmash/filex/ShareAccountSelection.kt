package io.github.mgarmash.filex

import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.ServerAccount

internal fun chooseInitialShareAccount(
    accounts: List<ServerAccount>,
    lastShareAccountId: AccountId?,
    activeAccountId: AccountId?,
): AccountId? = when {
    accounts.isEmpty() -> null
    accounts.size == 1 -> accounts.single().id
    else -> sequenceOf(lastShareAccountId, activeAccountId, accounts.firstOrNull()?.id)
        .filterNotNull()
        .firstOrNull { candidate -> accounts.any { it.id == candidate } }
}
