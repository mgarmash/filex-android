package io.github.mgarmash.filex.ui.account

import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.ServerAccount
import io.github.mgarmash.filex.ui.theme.FilexTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class AccountNavigationListTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun wideAccountRowsExposeLabelsAndSwitchTheOwningAccountOnly() {
        val first = AccountId("00000000-0000-4000-8000-000000000001")
        val second = AccountId("00000000-0000-4000-8000-000000000002")
        var selected: AccountId? = null
        var addClicked = false
        val items = listOf(
            AccountSwitcherItem(account(first, "First files"), active = true, requiresReauth = false, hasProblem = true),
            AccountSwitcherItem(account(second, "Second files"), active = false, requiresReauth = true),
        )

        composeRule.setContent {
            FilexTheme {
                AccountNavigationList(
                    items = items,
                    currentAccountId = first,
                    onSelect = { selected = it },
                    onAddAccount = { addClicked = true },
                )
            }
        }

        val row = composeRule.onNodeWithTag("wide-account-row-${second.value}")
            .assertIsDisplayed()
            .assertHasClickAction()
        val semantics = row.fetchSemanticsNode().config
        assertEquals(Role.Button, semantics.getOrNull(SemanticsProperties.Role))
        assertEquals("Switch to Second files", semantics.getOrNull(SemanticsActions.OnClick)?.label)

        row.performClick()
        assertEquals(second, selected)

        composeRule.onNodeWithText("Sync attention needed").assertIsDisplayed()

        composeRule.onNodeWithTag("wide-account-add").performClick()
        assertEquals(true, addClicked)
    }

    private fun account(id: AccountId, displayName: String) = ServerAccount(
        id = id,
        serverUrl = "https://${displayName.lowercase().replace(' ', '-')}.example",
        userId = 1L,
        email = "user@example.com",
        username = "user",
        locale = null,
        displayName = displayName,
        serverInfo = null,
        serverInfoFetchedAt = null,
        createdAt = 1L,
        lastUsedAt = 1L,
    )
}
