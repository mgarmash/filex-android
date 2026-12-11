package io.github.mgarmash.filex.ui.account

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import io.github.mgarmash.filex.data.repo.AuthState
import io.github.mgarmash.filex.model.Account
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.ServerAccount
import io.github.mgarmash.filex.ui.theme.FilexTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccountDetailContentTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun accountDrillDownOpensNotificationsSettingsAndSharesForThatAccount() {
        val clicks = mutableListOf<String>()

        composeRule.setContent {
            FilexTheme {
                AccountDetailContent(
                    item = item(requiresReauth = false),
                    loaded = true,
                    onBack = {},
                    onRename = {},
                    onOpenNotifications = { clicks += "notifications" },
                    onOpenNotificationSettings = { clicks += "notification-settings" },
                    onOpenShares = { clicks += "shares" },
                    onReauthenticate = {},
                    onSignOut = {},
                )
            }
        }

        composeRule.onNodeWithTag("account-notifications-row").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("account-notification-settings-row").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("account-shares-row").assertIsDisplayed().performClick()

        assertEquals(listOf("notifications", "notification-settings", "shares"), clicks)
    }

    @Test
    fun reauthenticationStateAndSignOutManagementStayInAccountDrillDown() {
        var reauthenticateClicked = false
        var signOutClicked = false

        composeRule.setContent {
            FilexTheme {
                AccountDetailContent(
                    item = item(requiresReauth = true),
                    loaded = true,
                    onBack = {},
                    onRename = {},
                    onOpenNotifications = {},
                    onOpenNotificationSettings = {},
                    onOpenShares = {},
                    onReauthenticate = { reauthenticateClicked = true },
                    onSignOut = { signOutClicked = true },
                )
            }
        }

        composeRule.onNodeWithText("Sign-in required").assertIsDisplayed()
        composeRule.onNodeWithText("Sign in again").performScrollTo().assertIsDisplayed().performClick()
        composeRule.onNodeWithText("Sign out").performScrollTo().assertIsDisplayed().performClick()

        assertEquals(true, reauthenticateClicked)
        assertEquals(true, signOutClicked)
    }

    private fun item(requiresReauth: Boolean): AccountListItem {
        val serverAccount = ServerAccount(
            id = ACCOUNT_ID,
            serverUrl = "https://files.example/root",
            userId = 7L,
            email = "user@example.com",
            username = "user",
            locale = null,
            displayName = "Work files",
            serverInfo = null,
            serverInfoFetchedAt = null,
            createdAt = 1L,
            lastUsedAt = 1L,
        )
        val profile = Account(
            userId = 7L,
            email = "user@example.com",
            username = "user",
            locale = null,
        )
        return AccountListItem(
            account = serverAccount,
            authState = if (requiresReauth) {
                AuthState.Reauthenticate(ACCOUNT_ID, profile)
            } else {
                AuthState.SignedOut
            },
            signingOut = false,
        )
    }

    companion object {
        private val ACCOUNT_ID = AccountId("00000000-0000-4000-8000-000000000001")
    }
}
