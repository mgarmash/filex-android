@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package io.github.mgarmash.filex.ui.shell

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import io.github.mgarmash.filex.ui.theme.FilexTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

private val TEST_TOP_INSET = 32.dp

@RunWith(RobolectricTestRunner::class)
class ShellInsetsTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun consumedShellInsetsDoNotPadNestedTopBarAgain() {
        composeRule.setContent {
            FilexTheme {
                Column {
                    Box(modifier = Modifier.height(180.dp)) {
                        NestedTopBar(useShellInsets = true, testTag = "consumed-top-bar")
                    }
                    Box(modifier = Modifier.height(180.dp)) {
                        NestedTopBar(useShellInsets = false, testTag = "unconsumed-top-bar")
                    }
                }
            }
        }

        val consumedHeight = composeRule.onNodeWithTag("consumed-top-bar").height()
        val unconsumedHeight = composeRule.onNodeWithTag("unconsumed-top-bar").height()
        assertTrue(unconsumedHeight > consumedHeight)
        assertEquals(TEST_TOP_INSET.value, unconsumedHeight - consumedHeight, 0.5f)
    }
}

private fun SemanticsNodeInteraction.height(): Float =
    getBoundsInRoot().let { it.bottom - it.top }.value

@Composable
private fun NestedTopBar(useShellInsets: Boolean, testTag: String) {
    val insets = WindowInsets(0.dp, TEST_TOP_INSET, 0.dp, 0.dp)
    Scaffold(
        contentWindowInsets = insets,
        modifier = Modifier.fillMaxSize(),
    ) { shellPadding ->
        Column(
            modifier = if (useShellInsets) {
                Modifier.fillMaxSize().shellContentInsets(shellPadding)
            } else {
                Modifier.fillMaxSize().padding(shellPadding)
            },
        ) {
            Scaffold(
                topBar = {
                    TopAppBar(
                        title = { Text("Files") },
                        windowInsets = insets,
                        modifier = Modifier.testTag(testTag),
                    )
                },
            ) { contentPadding ->
                Box(modifier = Modifier.padding(contentPadding))
            }
        }
    }
}
