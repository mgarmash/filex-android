package io.github.mgarmash.filex.ui.preview

import android.graphics.Bitmap
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class PdfRenderPipelineTest {
    @Test
    fun renderUsesFitWidthAspectRatioAndCachesRepeatedRequests() {
        val document = FakePdfDocument(pageCount = 1, pageWidth = 50, pageHeight = 100)
        val pipeline = PdfRenderPipeline(document)

        val first = pipeline.renderPage(0, 100)
        val second = pipeline.renderPage(0, 100)

        assertEquals(100, first.width)
        assertEquals(200, first.height)
        assertSame(first, second)
        assertEquals(1, document.renderCalls.size)
        pipeline.close()
    }

    @Test
    fun differentWidthsAreSeparateRenderings() {
        val document = FakePdfDocument(pageCount = 1, pageWidth = 50, pageHeight = 100)
        val pipeline = PdfRenderPipeline(document)

        pipeline.renderPage(0, 100)
        pipeline.renderPage(0, 200)

        assertEquals(2, document.renderCalls.size)
        assertEquals(100 to 200, document.renderCalls[0].let { it.width to it.height })
        assertEquals(200 to 400, document.renderCalls[1].let { it.width to it.height })
        pipeline.close()
    }

    @Test
    fun veryLargeBitmapsAreDownscaledWithinThePixelBudget() {
        val size = PdfRenderPipeline.scaledRenderSize(
            pageWidth = 100,
            pageHeight = 100,
            targetWidthPx = PdfRenderPipeline.MAX_RENDER_DIMENSION_PX,
        )

        assertTrue(size.width <= PdfRenderPipeline.MAX_RENDER_DIMENSION_PX)
        assertTrue(size.height <= PdfRenderPipeline.MAX_RENDER_DIMENSION_PX)
        assertTrue(size.width.toLong() * size.height <= PdfRenderPipeline.MAX_BITMAP_PIXELS)
    }

    @Test
    fun fitWidthHeightPreservesPageAspectRatio() {
        assertEquals(
            200,
            PdfRenderPipeline.fitWidthHeightPx(pageWidth = 50, pageHeight = 100, targetWidthPx = 100),
        )
    }

    @Test
    fun closeClosesTheDocument() {
        val document = FakePdfDocument(pageCount = 1, pageWidth = 50, pageHeight = 100)
        val pipeline = PdfRenderPipeline(document)

        pipeline.close()

        assertTrue(document.closed)
    }

    private data class RenderCall(val pageIndex: Int, val width: Int, val height: Int)

    private class FakePdfDocument(
        override val pageCount: Int,
        private val pageWidth: Int,
        private val pageHeight: Int,
    ) : PdfDocument {
        val renderCalls = mutableListOf<RenderCall>()
        var closed = false

        override fun pageSize(pageIndex: Int): PdfPageSize = PdfPageSize(pageWidth, pageHeight)

        override fun renderPage(pageIndex: Int, width: Int, height: Int): Bitmap {
            renderCalls += RenderCall(pageIndex, width, height)
            return Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        }

        override fun close() {
            closed = true
        }
    }
}
