package io.github.mgarmash.filex.ui.preview

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertHasClickAction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import coil3.ImageLoader
import coil3.imageDecoderEnabled
import coil3.request.SuccessResult
import io.github.mgarmash.filex.ui.FontScale2Content
import io.github.mgarmash.filex.ui.theme.FilexTheme
import java.io.File
import java.util.Base64
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@RunWith(RobolectricTestRunner::class)
class FilePreviewScreenTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun textViewerShowsContentCopyAndExternalActionsAtDefaultFontScale() {
        val file = cacheFile("notes.txt", "line one\nline two".toByteArray())
        setPreview(file, "text/plain")

        waitForTag("text-preview-content")
        composeRule.onNodeWithText("line one\nline two").assertIsDisplayed()
        composeRule.onNodeWithTag("preview-copy")
            .assertIsDisplayed()
            .assertHasClickAction()
        composeRule.onNodeWithTag("preview-overflow")
            .assertIsDisplayed()
            .assertHasClickAction()
            .performClick()
        composeRule.onNodeWithTag("preview-open-external")
            .assertIsDisplayed()
            .assertHasClickAction()
        composeRule.onNodeWithTag("preview-share")
            .assertIsDisplayed()
            .assertHasClickAction()
    }

    @Test
    fun textViewerRemainsUsableAtFontScale2() {
        val file = cacheFile("large-font.txt", "large font text".toByteArray())
        setPreview(file, "text/plain", fontScale2 = true)

        waitForTag("text-preview-content")
        composeRule.onNodeWithText("large font text").assertIsDisplayed()
        composeRule.onNodeWithTag("preview-copy")
            .assertIsDisplayed()
            .assertHasClickAction()
        composeRule.onNodeWithTag("preview-overflow")
            .assertIsDisplayed()
            .assertHasClickAction()
    }

    @Test
    fun markdownViewerRendersAndTogglesRawAtDefaultFontScale() {
        val markdown = "# Heading\n\nSome **bold** text.\n"
        val file = cacheFile("notes.md", markdown.toByteArray())
        setPreview(file, "text/markdown")

        waitForTag("markdown-rendered-content")
        waitForText("Heading")
        composeRule.onNodeWithText("Heading").assertIsDisplayed()
        composeRule.onNodeWithTag("markdown-rendered-toggle")
            .assertIsDisplayed()
            .assertHasClickAction()
        composeRule.onNodeWithTag("markdown-raw-toggle")
            .assertIsDisplayed()
            .assertHasClickAction()
            .performClick()

        waitForTag("markdown-raw-content")
        composeRule.onNodeWithText("# Heading", substring = true).assertIsDisplayed()
    }

    @Test
    fun markdownViewerRemainsUsableAtFontScale2() {
        val file = cacheFile("large-font.md", "# Large heading\n\nBody text.\n".toByteArray())
        setPreview(file, "text/markdown", fontScale2 = true)

        waitForTag("markdown-rendered-content")
        composeRule.onNodeWithTag("markdown-rendered-toggle")
            .assertIsDisplayed()
            .assertHasClickAction()
        composeRule.onNodeWithTag("markdown-raw-toggle")
            .assertIsDisplayed()
            .assertHasClickAction()
        composeRule.onNodeWithTag("preview-copy")
            .assertIsDisplayed()
            .assertHasClickAction()
    }


    @Test
    fun pdfViewerUsesUnifiedScaffoldAndKeepsExternalFallback() {
        val file = cacheFile("report.pdf", byteArrayOf(0x25, 0x50, 0x44, 0x46))
        setPreview(file, "application/pdf")

        waitForTag("pdf-error-open-external")
        composeRule.onNodeWithText("report.pdf").assertIsDisplayed()
        composeRule.onNodeWithTag("preview-overflow")
            .assertIsDisplayed()
            .assertHasClickAction()
        composeRule.onNodeWithTag("pdf-error-open-external")
            .assertIsDisplayed()
            .assertHasClickAction()
    }

    @Test
    fun imageViewerShowsZoomableImageAtDefaultFontScale() {
        val file = cacheFile("photo.png", PNG_BYTES)
        setPreview(file, "image/png")

        waitForTag("image-preview-image")
        composeRule.onNodeWithTag("image-preview-image").assertIsDisplayed()
        composeRule.onNodeWithTag("preview-overflow")
            .assertIsDisplayed()
            .assertHasClickAction()
    }

    @Test
    fun imageViewerRemainsUsableAtFontScale2() {
        val file = cacheFile("large-font.png", PNG_BYTES)
        setPreview(file, "image/png", fontScale2 = true)

        waitForTag("image-preview-image")
        composeRule.onNodeWithTag("image-preview-image").assertIsDisplayed()
        composeRule.onNodeWithTag("preview-overflow")
            .assertIsDisplayed()
            .assertHasClickAction()
    }

    @Test
    fun imagePreviewRequestDecodesLocalFile() = runTest {
        val context = RuntimeEnvironment.getApplication()
        val file = cacheFile("decode.png", PNG_BYTES)
        val imageLoader = ImageLoader.Builder(context)
            .imageDecoderEnabled(false)
            .build()

        val result = imageLoader.execute(imagePreviewRequest(context, file))

        assertTrue(result.toString(), result is SuccessResult)
        imageLoader.shutdown()
    }

    private fun setPreview(file: File, mimeType: String, fontScale2: Boolean = false) {
        val context = RuntimeEnvironment.getApplication()
        val imageLoader = ImageLoader.Builder(context).build()
        composeRule.setContent {
            val content: @Composable () -> Unit = {
                FilePreviewRoute(
                    filePath = file.absolutePath,
                    mimeType = mimeType,
                    imageLoader = imageLoader,
                    onBack = {},
                )
            }
            if (fontScale2) {
                FontScale2Content(content = content)
            } else {
                FilexTheme(content = content)
            }
        }
    }

    private fun waitForTag(tag: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun waitForText(text: String) {
        composeRule.waitUntil(timeoutMillis = 5_000) {
            composeRule.onAllNodesWithText(text).fetchSemanticsNodes().isNotEmpty()
        }
    }

    private fun cacheFile(name: String, bytes: ByteArray): File {
        val context = RuntimeEnvironment.getApplication()
        return File(context.cacheDir, "open/tests/$name").apply {
            parentFile?.mkdirs()
            writeBytes(bytes)
        }
    }

    private companion object {
        val PNG_BYTES: ByteArray = Base64.getDecoder().decode(
            "iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mP8z8BQDwAEhQGAhKmMIQAAAABJRU5ErkJggg==",
        )
    }
}
