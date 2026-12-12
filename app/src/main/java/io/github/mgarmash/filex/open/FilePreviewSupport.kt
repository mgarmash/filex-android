package io.github.mgarmash.filex.open

enum class FilePreviewKind {
    TEXT,
    IMAGE,
    MARKDOWN,
    PDF,
}

data class FilePreviewPlan(
    val kind: FilePreviewKind,
    val sizeBytes: Long,
    val maxBytes: Long,
) {
    val withinLimit: Boolean
        get() = sizeBytes <= maxBytes
}

/** Classifies the local open flow into the read-only in-app preview surfaces. */
object FilePreviewSupport {
    const val TEXT_MAX_BYTES = 2L * 1024L * 1024L
    const val MARKDOWN_MAX_BYTES = 2L * 1024L * 1024L
    const val IMAGE_MAX_BYTES = 25L * 1024L * 1024L
    const val PDF_MAX_BYTES = 64L * 1024L * 1024L
    const val PDF_MAX_PAGES = 300

    fun kind(fileName: String, mimeType: String?): FilePreviewKind? {
        val family = OpenFileMimeTypes.family(fileName, mimeType)
        val resolvedMime = OpenFileMimeTypes.resolve(mimeType, fileName).value
        return when (family) {
            FileTypeFamily.IMAGE -> FilePreviewKind.IMAGE
            FileTypeFamily.MARKDOWN -> FilePreviewKind.MARKDOWN
            FileTypeFamily.PDF -> FilePreviewKind.PDF
            FileTypeFamily.CODE -> FilePreviewKind.TEXT
            FileTypeFamily.TEXT_DOCUMENT -> if (isPreviewableDocumentText(resolvedMime)) {
                FilePreviewKind.TEXT
            } else {
                null
            }
            FileTypeFamily.SPREADSHEET -> if (isPreviewableSpreadsheetText(resolvedMime)) {
                FilePreviewKind.TEXT
            } else {
                null
            }
            FileTypeFamily.VIDEO,
            FileTypeFamily.AUDIO,
            FileTypeFamily.PRESENTATION,
            FileTypeFamily.ARCHIVE,
            FileTypeFamily.APK,
            FileTypeFamily.UNKNOWN,
            -> null
        }
    }

    fun maxBytes(kind: FilePreviewKind): Long = when (kind) {
        FilePreviewKind.TEXT -> TEXT_MAX_BYTES
        FilePreviewKind.MARKDOWN -> MARKDOWN_MAX_BYTES
        FilePreviewKind.IMAGE -> IMAGE_MAX_BYTES
        FilePreviewKind.PDF -> PDF_MAX_BYTES
    }

    fun plan(fileName: String, mimeType: String?, sizeBytes: Long): FilePreviewPlan? {
        val previewKind = kind(fileName, mimeType) ?: return null
        return FilePreviewPlan(
            kind = previewKind,
            sizeBytes = sizeBytes,
            maxBytes = maxBytes(previewKind),
        )
    }

    private fun isPreviewableDocumentText(mimeType: String): Boolean =
        mimeType.startsWith("text/") || mimeType == "application/rtf"

    private fun isPreviewableSpreadsheetText(mimeType: String): Boolean =
        mimeType == "text/csv" || mimeType == "text/tab-separated-values"
}
