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
        assertNull(chooseInitialShareAccount(emptyList(), first.id, first.id))
    }

    @Test
    fun singleAccountKeepsExistingAutomaticFlow() {
        assertEquals(first.id, chooseInitialShareAccount(listOf(first), null, null))
    }

    @Test
    fun rememberedShareAccountWinsForMultipleAccounts() {
        assertEquals(second.id, chooseInitialShareAccount(listOf(first, second), second.id, first.id))
    }

    @Test
    fun staleRememberedAccountFallsBackToActiveThenFirst() {
        val stale = AccountId("00000000-0000-4000-8000-000000000099")
        assertEquals(first.id, chooseInitialShareAccount(listOf(first, second), stale, first.id))
        assertEquals(first.id, chooseInitialShareAccount(listOf(first, second), stale, stale))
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
