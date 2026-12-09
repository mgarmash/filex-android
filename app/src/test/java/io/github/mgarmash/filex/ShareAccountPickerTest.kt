package io.github.mgarmash.filex

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import io.github.mgarmash.filex.model.AccountId
import io.github.mgarmash.filex.model.ServerAccount
import io.github.mgarmash.filex.ui.theme.FilexTheme
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ShareAccountPickerTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun cancellingAccountChoiceDoesNotContinueToFolderPickingOrUpload() {
        var continued = false
        var cancelled = false
        composeRule.setContent {
            FilexTheme {
                ShareAccountPicker(
                    accounts = listOf(account(FIRST), account(SECOND)),
                    selectedAccountId = FIRST,
                    onSelect = {},
                    onContinue = { continued = true },
                    onCancel = { cancelled = true },
                )
            }
        }

        composeRule.onNodeWithTag("share-account-cancel").performClick()

        assertTrue(cancelled)
        assertFalse(continued)
    }

    @Test
    fun explicitAccountChoiceIsRequiredBeforeContinuing() {
        val selectedState = mutableStateOf<AccountId?>(null)
        var continued = false
        composeRule.setContent {
            FilexTheme {
                ShareAccountPicker(
                    accounts = listOf(account(FIRST), account(SECOND)),
                    selectedAccountId = selectedState.value,
                    onSelect = { selectedState.value = it },
                    onContinue = { continued = true },
                    onCancel = {},
                )
            }
        }

        composeRule.onNodeWithTag("share-account-${SECOND.value}").performClick()
        composeRule.onNodeWithTag("share-account-continue").performClick()

        assertTrue(continued)
        assertTrue(selectedState.value == SECOND)
    }

    private fun account(id: AccountId) = ServerAccount(
        id = id,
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

    companion object {
        val FIRST = AccountId("00000000-0000-4000-8000-000000000001")
        val SECOND = AccountId("00000000-0000-4000-8000-000000000002")
    }
}
