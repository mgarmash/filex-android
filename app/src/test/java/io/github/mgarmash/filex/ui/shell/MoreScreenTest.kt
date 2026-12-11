package io.github.mgarmash.filex.ui.shell

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.mgarmash.filex.data.repo.AuthState
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.ServerAccount
import io.github.mgarmash.filex.ui.theme.FilexTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class MoreScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun accountsAreSingleRowsAndPerAccountEntriesAreNotDuplicatedFlat() {
        val work = account(WORK_ACCOUNT_ID, displayName = "Work files", host = "work.example", email = "work@example.com")
        val personal = account(PERSONAL_ACCOUNT_ID, displayName = "Personal", host = "home.example", email = "me@example.com")

        composeRule.setContent {
            FilexTheme {
                MoreScreen(
                    accounts = listOf(work, personal),
                    authStates = emptyMap(),
                    unreadCounts = mapOf(WORK_ACCOUNT_ID to 2),
                    onAccount = {},
                    onAddAccount = {},
                    onSettings = {},
                    onDiagnostics = {},
                    onLicenses = {},
                    onAbout = {},
                )
            }
        }

        composeRule.onNodeWithText("Accounts").assertIsDisplayed()
        composeRule.onNodeWithTag("more-account-row-${WORK_ACCOUNT_ID.value}").assertIsDisplayed()
        composeRule.onNodeWithTag("more-account-row-${PERSONAL_ACCOUNT_ID.value}").assertIsDisplayed()
        composeRule.onNodeWithText("Add account").assertIsDisplayed()
        composeRule.onNodeWithText("2 unread notifications", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Shares · Work files").assertDoesNotExist()
        composeRule.onNodeWithText("Notifications · Work files").assertDoesNotExist()
        composeRule.onNodeWithText("Shares · Personal").assertDoesNotExist()
        composeRule.onNodeWithText("Notifications · Personal").assertDoesNotExist()
    }

    @Test
    fun accountRowsAndAddAccountUseAccountDrillDownCallbacks() {
        var opened: AccountId? = null
        var addClicked = false
        val work = account(WORK_ACCOUNT_ID, displayName = "Work files", host = "work.example", email = "work@example.com")

        composeRule.setContent {
            FilexTheme {
                MoreScreen(
                    accounts = listOf(work),
                    authStates = emptyMap(),
                    unreadCounts = emptyMap(),
                    onAccount = { opened = it },
                    onAddAccount = { addClicked = true },
                    onSettings = {},
                    onDiagnostics = {},
                    onLicenses = {},
                    onAbout = {},
                )
            }
        }

        composeRule.onNodeWithTag("more-account-row-${WORK_ACCOUNT_ID.value}").performClick()
        assertEquals(WORK_ACCOUNT_ID, opened)
        composeRule.onNodeWithTag("more-add-account-row").performClick()
        assertEquals(true, addClicked)
    }

    @Test
    fun generalDestinationsAreShortTopLevelEntries() {
        val clicks = mutableListOf<String>()

        composeRule.setContent {
            FilexTheme {
                MoreScreen(
                    accounts = emptyList(),
                    authStates = emptyMap<AccountId, AuthState>(),
                    unreadCounts = emptyMap(),
                    onAccount = {},
                    onAddAccount = {},
                    onSettings = { clicks += "settings" },
                    onDiagnostics = { clicks += "diagnostics" },
                    onLicenses = { clicks += "licenses" },
                    onAbout = { clicks += "about" },
                )
            }
        }

        composeRule.onNodeWithTag("more-settings-row").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("more-diagnostics-row").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("more-licenses-row").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("more-about-row").performScrollTo().assertIsDisplayed().performClick()

        assertEquals(listOf("settings", "diagnostics", "licenses", "about"), clicks)
    }

    private fun account(id: AccountId, displayName: String, host: String, email: String) = ServerAccount(
        id = id,
        serverUrl = "https://$host/root",
        userId = 7L,
        email = email,
        username = "user",
        locale = null,
        displayName = displayName,
        serverInfo = null,
        serverInfoFetchedAt = null,
        createdAt = 1L,
        lastUsedAt = 1L,
    )

    companion object {
        private val WORK_ACCOUNT_ID = AccountId("00000000-0000-4000-8000-000000000001")
        private val PERSONAL_ACCOUNT_ID = AccountId("00000000-0000-4000-8000-000000000002")
    }
}
