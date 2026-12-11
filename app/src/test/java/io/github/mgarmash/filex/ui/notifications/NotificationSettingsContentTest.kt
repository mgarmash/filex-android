package io.github.mgarmash.filex.ui.notifications

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import io.github.mgarmash.filex.push.UnifiedPushControllerState
import io.github.mgarmash.filex.ui.theme.FilexTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class NotificationSettingsContentTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun notificationSettingsArePresentedForOneOwningAccount() {
        composeRule.setContent {
            FilexTheme {
                NotificationSettingsContent(
                    accountLabel = "Work files",
                    enabledCategories = emptySet(),
                    onCategoryChange = { _, _ -> },
                    unifiedPushState = UnifiedPushControllerState(),
                    onInstantPushChange = {},
                    onInstantPushCredentials = { _, _ -> },
                    onInstantPushCancel = {},
                    onBack = {},
                )
            }
        }

        composeRule.onNodeWithText("Notification settings · Work files").assertIsDisplayed()
        composeRule.onNodeWithText("Account for instant notifications").assertDoesNotExist()
    }
}
