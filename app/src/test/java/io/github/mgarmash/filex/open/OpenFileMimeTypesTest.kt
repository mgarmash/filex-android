package io.github.mgarmash.filex.open

import org.junit.Assert.assertEquals
import org.junit.Test

class OpenFileMimeTypesTest {
    @Test
    fun serverTypeWinsOverExtension() {
        val resolved = OpenFileMimeTypes.resolve("application/pdf", "renamed.jpg")

        assertEquals("application/pdf", resolved.value)
        assertEquals(MimeTypeSource.SERVER, resolved.source)
    }

    @Test
    fun requiredTypesResolveFromExtensionWhenServerTypeIsMissing() {
        val expected = mapOf(
            "pdf" to "application/pdf",
            "jpg" to "image/jpeg",
            "png" to "image/png",
            "webp" to "image/webp",
            "txt" to "text/plain",
            "md" to "text/markdown",
            "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
            "mp4" to "video/mp4",
            "mp3" to "audio/mpeg",
            "zip" to "application/zip",
        )

        for ((extension, mimeType) in expected) {
            val resolved = OpenFileMimeTypes.resolve(null, "sample.$extension")
            assertEquals("$extension must resolve", mimeType, resolved.value)
            assertEquals(MimeTypeSource.EXTENSION, resolved.source)
        }
    }

    @Test
    fun octetStreamServerTypeFallsBackToExtension() {
        val resolved = OpenFileMimeTypes.resolve("application/octet-stream", "archive.zip")

        assertEquals("application/zip", resolved.value)
        assertEquals(MimeTypeSource.EXTENSION, resolved.source)
    }

    @Test
    fun missingServerTypeAndExtensionlessNameUseGenericBinary() {
        val resolved = OpenFileMimeTypes.resolve(null, "README")

        assertEquals(OpenFileMimeTypes.GENERIC_BINARY, resolved.value)
        assertEquals(MimeTypeSource.FALLBACK, resolved.source)
    }

    @Test
    fun octetStreamAndExtensionlessNameStayGenericBinary() {
        val resolved = OpenFileMimeTypes.resolve("application/octet-stream", "README")

        assertEquals(OpenFileMimeTypes.GENERIC_BINARY, resolved.value)
        assertEquals(MimeTypeSource.FALLBACK, resolved.source)
    }

    @Test
    fun serverParametersAndCaseAreNormalized() {
        val resolved = OpenFileMimeTypes.resolve(" Text/Plain ; charset=utf-8", "README")

        assertEquals("text/plain", resolved.value)
        assertEquals(MimeTypeSource.SERVER, resolved.source)
    }

    @Test
    fun invalidServerTypeFallsBackToExtension() {
        val resolved = OpenFileMimeTypes.resolve("not a mime type", "photo.PNG")

        assertEquals("image/png", resolved.value)
        assertEquals(MimeTypeSource.EXTENSION, resolved.source)
    }

    @Test
    fun hiddenFileWithoutExtensionUsesGenericBinary() {
        val resolved = OpenFileMimeTypes.resolve(null, ".pdf")

        assertEquals(OpenFileMimeTypes.GENERIC_BINARY, resolved.value)
        assertEquals(MimeTypeSource.FALLBACK, resolved.source)
    }
}
