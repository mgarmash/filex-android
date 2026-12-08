package io.github.mgarmash.filex.files

import org.junit.Assert.assertEquals
import org.junit.Test

class FileTypesTest {
    @Test
    fun resolvesMimeFromExtensionWhenServerMimeIsMissingOrGeneric() {
        assertEquals("application/pdf", FileTypes.resolveMimeType("Report.PDF", null))
        assertEquals("image/jpeg", FileTypes.resolveMimeType("photo.jpg", "application/octet-stream"))
        assertEquals("text/x-kotlin", FileTypes.resolveMimeType("main.kt", "text/plain"))
    }

    @Test
    fun specificServerMimeWinsOverExtension() {
        assertEquals("video/mp4", FileTypes.resolveMimeType("video.bin", "video/mp4"))
        assertEquals("text/csv", FileTypes.resolveMimeType("table.txt", "text/csv"))
    }

    @Test
    fun classifiesEveryIconFamily() {
        val cases = listOf(
            Triple("image.png", null, FileTypeFamily.IMAGE),
            Triple("video.mkv", null, FileTypeFamily.VIDEO),
            Triple("audio.flac", null, FileTypeFamily.AUDIO),
            Triple("report.pdf", null, FileTypeFamily.PDF),
            Triple("notes.docx", null, FileTypeFamily.TEXT_DOCUMENT),
            Triple("table.xlsx", null, FileTypeFamily.SPREADSHEET),
            Triple("slides.pptx", null, FileTypeFamily.PRESENTATION),
            Triple("backup.7z", null, FileTypeFamily.ARCHIVE),
            Triple("script.py", null, FileTypeFamily.CODE),
            Triple("app.apk", null, FileTypeFamily.APK),
            Triple("file.bin", null, FileTypeFamily.UNKNOWN),
        )

        cases.forEach { (name, mime, expected) ->
            assertEquals("$name", expected, FileTypes.family(name, mime))
        }
    }

    @Test
    fun extensionDisambiguatesBroadContainerAndTextTypes() {
        assertEquals(FileTypeFamily.TEXT_DOCUMENT, FileTypes.family("book.epub", "application/zip"))
        assertEquals(FileTypeFamily.SPREADSHEET, FileTypes.family("table.csv", "text/plain"))
        assertEquals(FileTypeFamily.CODE, FileTypes.family("script.sh", "text/plain"))
    }
}
