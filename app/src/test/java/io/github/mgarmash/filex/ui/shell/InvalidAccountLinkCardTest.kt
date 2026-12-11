package io.github.mgarmash.filex.ui.shell

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import io.github.mgarmash.filex.ui.theme.FilexTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class InvalidAccountLinkCardTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun multiAccountShapeExplainsThatTheUserCanChooseAServer() {
        composeRule.setContent {
            FilexTheme {
                InvalidAccountLinkCard(showServerChooserHint = true)
            }
        }

        composeRule.onNodeWithTag("invalid-account-link-error").assertIsDisplayed()
        composeRule.onNodeWithText("This link does not match a signed-in account").assertIsDisplayed()
        composeRule.onNodeWithText("Nothing was changed. Choose a server below.").assertIsDisplayed()
    }

    @Test
    fun singleAccountShapeDoesNotOfferAHiddenServerList() {
        composeRule.setContent {
            FilexTheme {
                InvalidAccountLinkCard(showServerChooserHint = false)
            }
        }

        composeRule.onNodeWithTag("invalid-account-link-error").assertIsDisplayed()
        composeRule.onNodeWithText("This link does not match a signed-in account").assertIsDisplayed()
        composeRule.onNodeWithText("Nothing was changed. Choose a server below.").assertDoesNotExist()
    }
}
