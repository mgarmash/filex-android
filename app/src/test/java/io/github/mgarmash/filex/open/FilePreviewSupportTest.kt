package io.github.mgarmash.filex.open

import io.github.mgarmash.filex.work.OpenFileAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FilePreviewSupportTest {
    @Test
    fun supportedFamiliesRouteToTheirPreviewKinds() {
        val cases = listOf(
            Triple("photo.jpg", FileTypeFamily.IMAGE, FilePreviewKind.IMAGE),
            Triple("notes.md", FileTypeFamily.MARKDOWN, FilePreviewKind.MARKDOWN),
            Triple("data.json", FileTypeFamily.CODE, FilePreviewKind.TEXT),
            Triple("layout.xml", FileTypeFamily.CODE, FilePreviewKind.TEXT),
            Triple("main.kt", FileTypeFamily.CODE, FilePreviewKind.TEXT),
            Triple("server.log", FileTypeFamily.TEXT_DOCUMENT, FilePreviewKind.TEXT),
            Triple("notes.txt", FileTypeFamily.TEXT_DOCUMENT, FilePreviewKind.TEXT),
            Triple("table.csv", FileTypeFamily.SPREADSHEET, FilePreviewKind.TEXT),
        )

        for ((fileName, expectedFamily, expectedKind) in cases) {
            assertEquals(fileName, expectedFamily, OpenFileMimeTypes.family(fileName, null))
            assertEquals(fileName, expectedKind, FilePreviewSupport.kind(fileName, null))
        }
    }

    @Test
    fun unsupportedFamiliesAndBinaryOfficeTypesStayExternal() {
        val unsupported = listOf(
            "document.docx",
            "book.epub",
            "workbook.xlsx",
            "slides.pptx",
            "report.pdf",
            "video.mp4",
            "song.flac",
            "archive.zip",
            "app.apk",
            "README",
        )

        for (fileName in unsupported) {
            assertNull(fileName, FilePreviewSupport.kind(fileName, null))
        }
    }

    @Test
    fun structuredSuffixTypesRouteToTextPreview() {
        assertEquals(FileTypeFamily.CODE, OpenFileMimeTypes.family("payload.bin", "application/problem+json"))
        assertEquals(FilePreviewKind.TEXT, FilePreviewSupport.kind("payload.bin", "application/problem+json"))
        assertEquals(FileTypeFamily.CODE, OpenFileMimeTypes.family("feed.bin", "application/atom+xml"))
        assertEquals(FilePreviewKind.TEXT, FilePreviewSupport.kind("feed.bin", "application/atom+xml"))
    }

    @Test
    fun markdownServerTypesRouteToMarkdownPreview() {
        assertEquals(FileTypeFamily.MARKDOWN, OpenFileMimeTypes.family("notes.md", "text/markdown"))
        assertEquals(FilePreviewKind.MARKDOWN, FilePreviewSupport.kind("notes.md", "text/markdown"))
        assertEquals(FilePreviewKind.MARKDOWN, FilePreviewSupport.kind("notes.markdown", "text/x-markdown"))
    }

    @Test
    fun onlyNonForcedViewRequestsUseInAppPreview() {
        assertTrue(
            FilePreviewSupport.useInAppPreview("notes.txt", null, OpenFileAction.VIEW),
        )
        assertFalse(
            FilePreviewSupport.useInAppPreview("notes.txt", null, OpenFileAction.VIEW, forceExternal = true),
        )
        assertFalse(
            FilePreviewSupport.useInAppPreview("notes.txt", null, OpenFileAction.EDIT),
        )
        assertFalse(
            FilePreviewSupport.useInAppPreview("notes.txt", null, OpenFileAction.SHARE),
        )
        assertFalse(
            FilePreviewSupport.useInAppPreview("report.pdf", null, OpenFileAction.VIEW),
        )
    }

    @Test
    fun hugeFileGuardUsesPerKindCaps() {
        val textAtCap = FilePreviewSupport.plan(
            "notes.txt",
            null,
            FilePreviewSupport.TEXT_MAX_BYTES,
        )
        val textOverCap = FilePreviewSupport.plan(
            "notes.txt",
            null,
            FilePreviewSupport.TEXT_MAX_BYTES + 1,
        )
        val markdownOverCap = FilePreviewSupport.plan(
            "notes.md",
            null,
            FilePreviewSupport.MARKDOWN_MAX_BYTES + 1,
        )
        val imageOverCap = FilePreviewSupport.plan(
            "photo.jpg",
            null,
            FilePreviewSupport.IMAGE_MAX_BYTES + 1,
        )

        assertTrue(textAtCap?.withinLimit == true)
        assertFalse(textOverCap?.withinLimit == true)
        assertFalse(markdownOverCap?.withinLimit == true)
        assertFalse(imageOverCap?.withinLimit == true)
        assertEquals(FilePreviewSupport.TEXT_MAX_BYTES, textOverCap?.maxBytes)
        assertEquals(FilePreviewSupport.MARKDOWN_MAX_BYTES, markdownOverCap?.maxBytes)
        assertEquals(FilePreviewSupport.IMAGE_MAX_BYTES, imageOverCap?.maxBytes)
    }
}
