package io.github.mgarmash.filex.ui.preview

import io.github.mgarmash.filex.open.FilePreviewKind
import io.github.mgarmash.filex.open.FilePreviewSupport
import java.io.File
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class FilePreviewLoaderTest {
    @get:Rule
    val temporaryFolder = TemporaryFolder()

    @Test
    fun textFileLoadsFormattedContent() = runTest {
        val (cacheDir, filesDir) = roots()
        val file = cacheFile(cacheDir, "data.json")
        file.writeText("{\"a\":1}")

        val state = FilePreviewLoader.load(file, null, cacheDir, filesDir) as FilePreviewLoadState.Ready

        assertEquals(FilePreviewKind.TEXT, state.kind)
        assertEquals(false, state.tooLarge)
        assertEquals(true, state.text?.jsonValidation?.valid)
        assertEquals("{\n  \"a\": 1\n}", state.text?.displayText)
    }

    @Test
    fun overlargeTextIsNotReadIntoMemory() = runTest {
        val (cacheDir, filesDir) = roots()
        val file = cacheFile(cacheDir, "large.log")
        file.writeBytes(ByteArray(FilePreviewSupport.TEXT_MAX_BYTES.toInt() + 1))

        val state = FilePreviewLoader.load(file, null, cacheDir, filesDir) as FilePreviewLoadState.Ready

        assertTrue(state.tooLarge)
        assertEquals(FilePreviewSupport.TEXT_MAX_BYTES, state.maxBytes)
        assertNull(state.text)
    }


    @Test
    fun pdfFileIsClassifiedWithoutReadingItAsText() = runTest {
        val (cacheDir, filesDir) = roots()
        val file = cacheFile(cacheDir, "report.pdf")
        file.writeBytes(byteArrayOf(0x25, 0x50, 0x44, 0x46, 0x00, 0x7f))

        val state = FilePreviewLoader.load(file, null, cacheDir, filesDir) as FilePreviewLoadState.Ready

        assertEquals(FilePreviewKind.PDF, state.kind)
        assertEquals(false, state.tooLarge)
        assertEquals(FilePreviewSupport.PDF_MAX_BYTES, state.maxBytes)
        assertNull(state.text)
    }

    @Test
    fun filesOutsideTheOpenCacheAndPinsAreRejected() = runTest {
        val (cacheDir, filesDir) = roots()
        val outside = temporaryFolder.newFile("outside.txt").apply { writeText("outside") }

        val state = FilePreviewLoader.load(outside, null, cacheDir, filesDir)

        assertEquals(FilePreviewLoadState.Missing, state)
    }

    private fun roots(): Pair<File, File> {
        val cacheDir = temporaryFolder.newFolder("cache")
        val filesDir = temporaryFolder.newFolder("files")
        return cacheDir to filesDir
    }

    private fun cacheFile(cacheDir: File, name: String): File =
        File(cacheDir, "open/test/$name").apply { parentFile?.mkdirs() }
}
