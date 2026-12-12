package io.github.mgarmash.filex.ui.preview

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.io.File
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.sqrt

data class PdfPageSize(val width: Int, val height: Int)

data class PdfPageSpec(val index: Int, val width: Int, val height: Int)

data class PdfRenderSize(val width: Int, val height: Int)

/** Testable abstraction over the platform PDF renderer. */
interface PdfDocument : Closeable {
    val pageCount: Int
    fun pageSize(pageIndex: Int): PdfPageSize
    fun renderPage(pageIndex: Int, width: Int, height: Int): Bitmap
}

fun interface PdfDocumentFactory {
    fun open(file: File): PdfDocument
}

class PlatformPdfDocumentFactory : PdfDocumentFactory {
    override fun open(file: File): PdfDocument = PlatformPdfDocument(file)
}

private class PlatformPdfDocument(file: File) : PdfDocument {
    private val descriptor = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    private val renderer = try {
        PdfRenderer(descriptor)
    } catch (error: Exception) {
        descriptor.close()
        throw error
    }

    override val pageCount: Int
        get() = renderer.pageCount

    override fun pageSize(pageIndex: Int): PdfPageSize {
        val page = renderer.openPage(pageIndex)
        return try {
            PdfPageSize(page.width, page.height)
        } finally {
            page.close()
        }
    }

    override fun renderPage(pageIndex: Int, width: Int, height: Int): Bitmap {
        val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        val page = renderer.openPage(pageIndex)
        try {
            page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
        } finally {
            page.close()
        }
        return bitmap
    }

    override fun close() {
        try {
            renderer.close()
        } finally {
            descriptor.close()
        }
    }
}

/**
 * Width-fit bitmap pipeline with a small access-order cache. All methods are
 * synchronized because PdfRenderer implementations are not required to be
 * thread-safe; callers still invoke rendering from a background dispatcher.
 */
class PdfRenderPipeline(
    private val document: PdfDocument,
    private val maxCacheBytes: Long = 32L * 1024 * 1024,
    private val maxCacheEntries: Int = 6,
) : Closeable {
    val pageCount: Int = document.pageCount
    val pages: List<PdfPageSpec> = (0 until document.pageCount).map { index ->
        val size = document.pageSize(index)
        require(size.width > 0 && size.height > 0) { "PDF page ${index + 1} has invalid dimensions" }
        PdfPageSpec(index = index, width = size.width, height = size.height)
    }

    private val lock = Any()
    private val cache = LinkedHashMap<String, Bitmap>(16, 0.75f, true)
    private var cacheBytes = 0L
    private var closed = false

    fun renderPage(pageIndex: Int, targetWidthPx: Int): Bitmap = synchronized(lock) {
        check(!closed) { "PDF renderer is closed" }
        val page = pages.getOrNull(pageIndex) ?: throw IndexOutOfBoundsException("PDF page index $pageIndex")
        val renderSize = scaledRenderSize(page.width, page.height, targetWidthPx)
        val key = "$pageIndex:${renderSize.width}x${renderSize.height}"
        cache[key]?.let { return@synchronized it }
        val bitmap = document.renderPage(pageIndex, renderSize.width, renderSize.height)
        cache[key] = bitmap
        cacheBytes += bitmap.byteCount.toLong()
        trimCache()
        bitmap
    }

    private fun trimCache() {
        while (cache.isNotEmpty() && (cache.size > maxCacheEntries || cacheBytes > maxCacheBytes)) {
            val eldest = cache.entries.first()
            cacheBytes -= eldest.value.byteCount.toLong()
            cache.remove(eldest.key)
        }
    }

    override fun close() {
        synchronized(lock) {
            if (closed) return
            closed = true
            cache.clear()
            cacheBytes = 0L
            document.close()
        }
    }

    companion object {
        const val MAX_RENDER_DIMENSION_PX = 4096
        const val MAX_BITMAP_PIXELS = 8_000_000

        /** Height needed to show the full page when its width exactly fits [targetWidthPx]. */
        fun fitWidthHeightPx(pageWidth: Int, pageHeight: Int, targetWidthPx: Int): Int {
            require(pageWidth > 0 && pageHeight > 0) { "page dimensions must be positive" }
            val width = targetWidthPx.coerceAtLeast(1)
            return ceil(width.toDouble() * pageHeight.toDouble() / pageWidth.toDouble()).toInt().coerceAtLeast(1)
        }

        /**
         * Bitmap size for width-fit rendering. Extremely large or long pages are
         * downscaled to keep each raster within bounded memory; the page aspect
         * ratio is preserved and Compose scales the bitmap to the fit-width slot.
         */
        fun scaledRenderSize(pageWidth: Int, pageHeight: Int, targetWidthPx: Int): PdfRenderSize {
            require(pageWidth > 0 && pageHeight > 0) { "page dimensions must be positive" }
            var width = targetWidthPx.coerceIn(1, MAX_RENDER_DIMENSION_PX)
            var height = ceil(width.toDouble() * pageHeight.toDouble() / pageWidth.toDouble()).toInt().coerceAtLeast(1)
            if (height > MAX_RENDER_DIMENSION_PX) {
                val scale = MAX_RENDER_DIMENSION_PX.toDouble() / height.toDouble()
                height = MAX_RENDER_DIMENSION_PX
                width = floor(width.toDouble() * scale).toInt().coerceAtLeast(1)
            }
            val pixels = width.toLong() * height.toLong()
            if (pixels > MAX_BITMAP_PIXELS) {
                val scale = sqrt(MAX_BITMAP_PIXELS.toDouble() / pixels.toDouble())
                width = floor(width.toDouble() * scale).toInt().coerceAtLeast(1)
                height = floor(height.toDouble() * scale).toInt().coerceAtLeast(1)
            }
            return PdfRenderSize(width, height)
        }
    }
}
