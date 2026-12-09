package io.github.mgarmash.filex.nav

import io.github.mgarmash.filex.model.AccountId
import org.junit.Assert.assertEquals
import org.junit.Test

class AccountSwitchNavigationTest {
    private val first = AccountId("00000000-0000-4000-8000-000000000001")
    private val second = AccountId("00000000-0000-4000-8000-000000000002")

    @Test
    fun switchWithoutRememberedLocationLandsOnTargetStorageList() {
        assertEquals(
            listOf(Storages(second.value)),
            accountSwitchDestinations(second, emptyMap()),
        )
    }

    @Test
    fun switchRestoresOnlyTheTargetAccountsRememberedFolder() {
        val locations = mapOf(
            first to "Files://first-private",
            second to "Files://second-private",
        )

        assertEquals(
            listOf(
                Storages(second.value),
                Folder(accountId = second.value, path = "Files://second-private"),
            ),
            accountSwitchDestinations(second, locations),
        )
    }

    @Test
    fun anotherAccountsPathIsNeverCarriedAcross() {
        val locations = mapOf<AccountId, String?>(
            first to "Files://first-private",
            second to null,
        )

        assertEquals(
            listOf(Storages(second.value)),
            accountSwitchDestinations(second, locations),
        )
    }

    @Test
    fun filesHomeHierarchyStartsAtServersBeforeTheAccountSubtree() {
        assertEquals(
            listOf(
                Servers,
                Storages(second.value),
                Folder(accountId = second.value, path = "Files://second-private"),
            ),
            filesHierarchyDestinations(second, mapOf(second to "Files://second-private")),
        )
    }

}
