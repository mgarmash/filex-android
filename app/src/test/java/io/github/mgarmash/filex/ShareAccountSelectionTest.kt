package io.github.mgarmash.filex

import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.ServerAccount
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ShareAccountSelectionTest {
    private val first = account("00000000-0000-4000-8000-000000000001")
    private val second = account("00000000-0000-4000-8000-000000000002")

    @Test
    fun noAccountsMeansNoSelection() {
        assertNull(chooseInitialShareAccount(emptyList(), first.id))
    }

    @Test
    fun singleAccountKeepsExistingAutomaticFlow() {
        assertEquals(first.id, chooseInitialShareAccount(listOf(first), null))
    }

    @Test
    fun rememberedShareAccountWinsForMultipleAccounts() {
        assertEquals(second.id, chooseInitialShareAccount(listOf(first, second), second.id))
    }

    @Test
    fun staleRememberedAccountFallsBackToFirstAccount() {
        val stale = AccountId("00000000-0000-4000-8000-000000000099")
        assertEquals(first.id, chooseInitialShareAccount(listOf(first, second), stale))
    }

    private fun account(id: String) = ServerAccount(
        id = AccountId(id),
        serverUrl = "https://server.example/",
        userId = 7L,
        email = "user@example.com",
        username = "user",
        locale = null,
        displayName = null,
        serverInfo = null,
        serverInfoFetchedAt = null,
        createdAt = 1L,
        lastUsedAt = 1L,
    )
}
