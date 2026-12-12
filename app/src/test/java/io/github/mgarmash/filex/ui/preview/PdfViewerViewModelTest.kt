package io.github.mgarmash.filex.ui.preview

import android.graphics.Bitmap
import io.github.mgarmash.filex.open.FilePreviewSupport
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class PdfViewerViewModelTest {
    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    @Test
    fun documentAbovePageCapFallsBackToExternalOpen() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val file = managedPdf("too-many-pages.pdf")

        val viewModel = PdfViewerViewModel(
            file = file,
            cacheDir = context.cacheDir,
            filesDir = context.filesDir,
            documentFactory = PdfDocumentFactory { FakePdfDocument(FilePreviewSupport.PDF_MAX_PAGES + 1) },
            workDispatcher = StandardTestDispatcher(testScheduler),
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertEquals(PdfViewerError.TOO_MANY_PAGES, state.error)
        assertEquals(file, state.file)
        assertTrue(state.pages.isEmpty())
    }

    @Test
    fun validDocumentExposesPageSpecifications() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val file = managedPdf("valid.pdf")

        val viewModel = PdfViewerViewModel(
            file = file,
            cacheDir = context.cacheDir,
            filesDir = context.filesDir,
            documentFactory = PdfDocumentFactory { FakePdfDocument(pageCount = 2) },
            workDispatcher = StandardTestDispatcher(testScheduler),
        )
        advanceUntilIdle()

        val state = viewModel.uiState.value
        assertNull(state.error)
        assertEquals(2, state.pages.size)
        assertEquals(PdfPageSpec(index = 0, width = 50, height = 100), state.pages.first())
    }

    @Test
    fun documentOpenFailureIsAnInvalidDocumentFallback() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val file = managedPdf("invalid.pdf")

        val viewModel = PdfViewerViewModel(
            file = file,
            cacheDir = context.cacheDir,
            filesDir = context.filesDir,
            documentFactory = PdfDocumentFactory { throw IOException("not a pdf") },
            workDispatcher = StandardTestDispatcher(testScheduler),
        )
        advanceUntilIdle()

        assertEquals(PdfViewerError.INVALID_DOCUMENT, viewModel.uiState.value.error)
    }

    @Test
    fun fileAboveByteCapDoesNotOpenTheRenderer() = runTest {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val file = managedPdf("huge.pdf")
        RandomAccessFile(file, "rw").use { it.setLength(FilePreviewSupport.PDF_MAX_BYTES + 1) }
        var opened = false

        val viewModel = PdfViewerViewModel(
            file = file,
            cacheDir = context.cacheDir,
            filesDir = context.filesDir,
            documentFactory = PdfDocumentFactory {
                opened = true
                FakePdfDocument(pageCount = 1)
            },
            workDispatcher = StandardTestDispatcher(testScheduler),
        )
        advanceUntilIdle()

        assertEquals(PdfViewerError.FILE_TOO_LARGE, viewModel.uiState.value.error)
        assertFalse(opened)
    }

    private val context
        get() = RuntimeEnvironment.getApplication()

    private fun managedPdf(name: String): File {
        val file = File(context.cacheDir, "open/account/hash/$name")
        file.parentFile?.mkdirs()
        file.writeBytes(byteArrayOf(1, 2, 3))
        return file
    }

    private class FakePdfDocument(
        override val pageCount: Int,
    ) : PdfDocument {
        override fun pageSize(pageIndex: Int): PdfPageSize = PdfPageSize(50, 100)

        override fun renderPage(pageIndex: Int, width: Int, height: Int): Bitmap =
            Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

        override fun close() = Unit
    }
}
