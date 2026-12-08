package io.github.mgarmash.filex.ui.share

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import io.github.mgarmash.filex.ui.theme.FilexTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class ShareLinkCreateDialogTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun expiryChoicesAboveTheServerMaximumAreHidden() {
        composeRule.setContent {
            FilexTheme {
                ShareLinkCreateDialog(
                    serverMaxTtlDays = 3,
                    busy = false,
                    error = null,
                    onDismiss = {},
                    onCreate = {},
                )
            }
        }

        composeRule.onNodeWithTag("share-expiry-none").assertIsDisplayed()
        composeRule.onNodeWithTag("share-expiry-one-day").assertIsDisplayed()
        composeRule.onNodeWithTag("share-expiry-custom").assertIsDisplayed()
        composeRule.onNodeWithTag("share-expiry-seven-days").assertDoesNotExist()
    }

    @Test
    fun sevenDayExpiryIsShownWhenTheServerMaximumAllowsIt() {
        composeRule.setContent {
            FilexTheme {
                ShareLinkCreateDialog(
                    serverMaxTtlDays = 7,
                    busy = false,
                    error = null,
                    onDismiss = {},
                    onCreate = {},
                )
            }
        }

        composeRule.onNodeWithTag("share-expiry-seven-days").assertIsDisplayed()
    }
}
