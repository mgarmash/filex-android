package io.github.mgarmash.filex.ui.preview

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import io.github.mgarmash.filex.ui.FontScale2Content
import io.github.mgarmash.filex.ui.theme.FilexTheme
import java.io.File
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PdfViewerContentTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun defaultFontShowsPagesIndicatorAndPageFallback() {
        composeRule.setContent {
            FilexTheme {
                PdfViewerContent(
                    state = readyState(),
                    onOpenExternal = {},
                    renderPage = failingRenderer,
                )
            }
        }

        composeRule.onNodeWithText("Page 1 of 2").assertIsDisplayed()
        composeRule.onNodeWithTag("pdf-pages").assertIsDisplayed()
        composeRule.onNodeWithTag("pdf-page-0").assertIsDisplayed()
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText("This page could not be rendered.").fetchSemanticsNodes().isNotEmpty()
        }
        composeRule.onAllNodesWithText("This page could not be rendered.")[0].assertIsDisplayed()
    }

    @Test
    fun largeFontKeepsPageIndicatorVisible() {
        composeRule.setContent {
            FontScale2Content {
                PdfViewerContent(
                    state = readyState(),
                    onOpenExternal = {},
                    renderPage = failingRenderer,
                )
            }
        }

        composeRule.onNodeWithText("Page 1 of 2").assertIsDisplayed()
        composeRule.onNodeWithTag("pdf-page-indicator").assertIsDisplayed()
    }

    @Test
    fun largeFontErrorFallbackRemainsUsable() {
        var openedExternal = false

        composeRule.setContent {
            FontScale2Content {
                PdfViewerContent(
                    state = readyState().copy(
                        pages = emptyList(),
                        error = PdfViewerError.INVALID_DOCUMENT,
                    ),
                    onOpenExternal = { openedExternal = true },
                    renderPage = failingRenderer,
                )
            }
        }

        composeRule.onNodeWithText("PDF preview unavailable").assertIsDisplayed()
        composeRule.onNodeWithTag("pdf-error-open-external")
            .assertIsDisplayed()
            .assertHasClickAction()
            .performClick()
        assertTrue(openedExternal)
    }

    @Test
    fun pageCountGuardShowsExternalFallback() {
        var openedExternal = false

        composeRule.setContent {
            FilexTheme {
                PdfViewerContent(
                    state = readyState().copy(
                        pages = emptyList(),
                        error = PdfViewerError.TOO_MANY_PAGES,
                    ),
                    onOpenExternal = { openedExternal = true },
                    renderPage = failingRenderer,
                )
            }
        }

        composeRule.onNodeWithText("PDF preview unavailable").assertIsDisplayed()
        composeRule.onNodeWithTag("pdf-error-open-external")
            .assertIsDisplayed()
            .performClick()
        assertTrue(openedExternal)
    }

    private val failingRenderer: suspend (PdfPageSpec, Int) -> PdfPageRenderResult = { _, _ ->
        PdfPageRenderResult.Failure
    }

    private fun readyState() = PdfViewerUiState(
        fileName = "report.pdf",
        loading = false,
        file = File("report.pdf"),
        fileBytes = 1024L,
        pages = listOf(
            PdfPageSpec(index = 0, width = 612, height = 792),
            PdfPageSpec(index = 1, width = 612, height = 792),
        ),
    )
}
