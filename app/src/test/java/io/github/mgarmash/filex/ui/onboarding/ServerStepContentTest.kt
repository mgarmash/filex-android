package io.github.mgarmash.filex.ui.onboarding

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.data.repo.ServerCheckErrorKind
import io.github.mgarmash.filex.data.repo.ServerCheckFailure
import io.github.mgarmash.filex.ui.theme.FilexTheme
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class ServerStepContentTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun invalidUrlValidationMessageIsShown() {
        composeRule.setContent {
            FilexTheme {
                ServerStepContent(
                    serverUrl = "not a url",
                    checking = false,
                    error = ServerCheckFailure(
                        kind = ServerCheckErrorKind.INVALID_URL,
                        serverUrl = "not a url",
                    ),
                    onServerUrlChange = {},
                    onContinue = {},
                )
            }
        }

        val expected = RuntimeEnvironment.getApplication().getString(R.string.server_error_invalid_url)
        composeRule.onNodeWithTag("server_error")
            .assertIsDisplayed()
            .assertTextEquals(expected)
    }
}
