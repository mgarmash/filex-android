package io.github.mgarmash.filex.ui.servers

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
import io.github.mgarmash.filex.data.db.PinStatus
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.ServerAccount
import io.github.mgarmash.filex.ui.theme.FilexTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ServersScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    private val accountId = AccountId("00000000-0000-4000-8000-000000000001")

    @Test
    fun serverRowShowsIdentityStateAndAccessibleEnterAction() {
        var opened: AccountId? = null
        val account = account(displayName = "Work files")
        val item = ServerListItem(
            account = account,
            active = true,
            requiresReauth = false,
            signingOut = false,
            pinStatuses = listOf(PinStatus.SYNCING),
        )

        composeRule.setContent {
            FilexTheme {
                ServersContent(
                    items = listOf(item),
                    invalidAccountLink = false,
                    onOpenAccount = { opened = it },
                    onAddAccount = {},
                )
            }
        }

        composeRule.onNodeWithText("Work files").assertIsDisplayed()
        composeRule.onNodeWithText("files.example · user@example.com").assertIsDisplayed()
        composeRule.onNodeWithText("Syncing").assertIsDisplayed()
        composeRule.onNodeWithText("Active account").assertIsDisplayed()
        val row = composeRule.onNodeWithTag("server-row-${accountId.value}")
            .assertIsDisplayed()
            .assertHasClickAction()
        val semantics = row.fetchSemanticsNode().config
        assertEquals(Role.Button, semantics.getOrNull(SemanticsProperties.Role))
        assertEquals("Open Work files", semantics.getOrNull(SemanticsActions.OnClick)?.label)

        row.performClick()
        assertEquals(accountId, opened)
    }

    @Test
    fun invalidAccountErrorIsNonDestructiveAndAddAccountIsAvailable() {
        var addClicked = false
        val item = ServerListItem(
            account = account(),
            active = false,
            requiresReauth = true,
            signingOut = false,
            pinStatuses = emptyList(),
        )

        composeRule.setContent {
            FilexTheme {
                ServersContent(
                    items = listOf(item),
                    invalidAccountLink = true,
                    onOpenAccount = {},
                    onAddAccount = { addClicked = true },
                )
            }
        }

        composeRule.onNodeWithTag("servers-invalid-account-error").assertIsDisplayed()
        composeRule.onNodeWithText("Nothing was changed. Choose a server below.").assertIsDisplayed()
        composeRule.onNodeWithText("Sign-in required").assertIsDisplayed()
        composeRule.onNodeWithTag("servers-add-account-row")
            .assertIsDisplayed()
            .performClick()
        assertEquals(true, addClicked)
    }

    @Test
    fun syncPresentationPrioritizesAccountAndProblemStates() {
        assertEquals(
            ServerSyncPresentation.REAUTH,
            serverSyncPresentation(requiresReauth = true, signingOut = false, pinStatuses = listOf(PinStatus.ERROR)),
        )
        assertEquals(
            ServerSyncPresentation.SIGNING_OUT,
            serverSyncPresentation(requiresReauth = true, signingOut = true, pinStatuses = listOf(PinStatus.ERROR)),
        )
        assertEquals(
            ServerSyncPresentation.ATTENTION,
            serverSyncPresentation(false, false, listOf(PinStatus.SYNCING, PinStatus.ERROR)),
        )
        assertEquals(
            ServerSyncPresentation.SYNCING,
            serverSyncPresentation(false, false, listOf(PinStatus.QUEUED, PinStatus.SYNCING)),
        )
        assertEquals(
            ServerSyncPresentation.ATTENTION,
            serverSyncPresentation(false, false, emptyList(), hasFailedTransfer = true),
        )
    }

    private fun account(displayName: String? = null) = ServerAccount(
        id = accountId,
        serverUrl = "https://files.example/root",
        userId = 7L,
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
