package io.github.mgarmash.filex.open

import java.util.Locale

data class ResolvedMimeType(
    val value: String,
    val source: MimeTypeSource,
)

enum class MimeTypeSource { SERVER, EXTENSION, FALLBACK }

enum class FileTypeFamily {
    IMAGE,
    VIDEO,
    AUDIO,
    PDF,
    TEXT_DOCUMENT,
    MARKDOWN,
    SPREADSHEET,
    PRESENTATION,
    ARCHIVE,
    CODE,
    APK,
    UNKNOWN,
}

object OpenFileMimeTypes {
    const val GENERIC_BINARY = "application/octet-stream"
    private const val WILDCARD = "*/*"

    fun resolve(serverMimeType: String?, fileName: String): ResolvedMimeType {
        val server = normalize(serverMimeType)
        val byExtension = extensionOf(fileName)?.let { EXTENSION_TYPES[it] }
        if (byExtension != null && (server == null || isGeneric(server) || server in LOW_CONFIDENCE_TYPES)) {
            return ResolvedMimeType(byExtension, MimeTypeSource.EXTENSION)
        }
        if (server != null && !isGeneric(server)) {
            return ResolvedMimeType(server, MimeTypeSource.SERVER)
        }
        if (byExtension != null) {
            return ResolvedMimeType(byExtension, MimeTypeSource.EXTENSION)
        }
        return ResolvedMimeType(GENERIC_BINARY, MimeTypeSource.FALLBACK)
    }

    fun family(fileName: String, serverMimeType: String?): FileTypeFamily =
        familyForMime(resolve(serverMimeType, fileName).value)

    private fun familyForMime(mimeType: String): FileTypeFamily = when {
        mimeType == "application/vnd.android.package-archive" -> FileTypeFamily.APK
        mimeType == "application/pdf" -> FileTypeFamily.PDF
        mimeType in SPREADSHEET_TYPES -> FileTypeFamily.SPREADSHEET
        mimeType in PRESENTATION_TYPES -> FileTypeFamily.PRESENTATION
        mimeType in MARKDOWN_TYPES -> FileTypeFamily.MARKDOWN
        mimeType in DOCUMENT_TYPES -> FileTypeFamily.TEXT_DOCUMENT
        mimeType.startsWith("image/") -> FileTypeFamily.IMAGE
        mimeType.startsWith("video/") -> FileTypeFamily.VIDEO
        mimeType.startsWith("audio/") -> FileTypeFamily.AUDIO
        mimeType in ARCHIVE_TYPES -> FileTypeFamily.ARCHIVE
        mimeType in CODE_TYPES || mimeType.startsWith("text/x-") ||
            mimeType.endsWith("+json") || mimeType.endsWith("+xml") -> FileTypeFamily.CODE
        mimeType.startsWith("text/") -> FileTypeFamily.TEXT_DOCUMENT
        else -> FileTypeFamily.UNKNOWN
    }

    private fun normalize(raw: String?): String? {
        val value = raw?.substringBefore(';')?.trim()?.lowercase(Locale.ROOT)?.takeUnless { it.isEmpty() } ?: return null
        val slash = value.indexOf('/')
        if (slash <= 0 || slash != value.lastIndexOf('/') || slash == value.length - 1) return null
        if (value.any { it.isWhitespace() }) return null
        return value
    }

    private fun isGeneric(mimeType: String): Boolean =
        mimeType == GENERIC_BINARY || mimeType == WILDCARD

    private fun extensionOf(fileName: String): String? {
        val dot = fileName.lastIndexOf('.')
        if (dot <= 0 || dot == fileName.length - 1) return null
        return fileName.substring(dot + 1).lowercase(Locale.ROOT)
    }

    private val LOW_CONFIDENCE_TYPES = setOf(
        "binary/octet-stream",
        "application/x-unknown-content-type",
        "text/plain",
        "application/zip",
    )

    private val MARKDOWN_TYPES = setOf(
        "text/markdown",
        "text/x-markdown",
    )

    private val DOCUMENT_TYPES = setOf(
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.oasis.opendocument.text",
        "application/rtf",
        "application/epub+zip",
        "text/rtf",
    )

    private val SPREADSHEET_TYPES = setOf(
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.oasis.opendocument.spreadsheet",
        "text/csv",
        "text/tab-separated-values",
    )

    private val PRESENTATION_TYPES = setOf(
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/vnd.oasis.opendocument.presentation",
    )

    private val ARCHIVE_TYPES = setOf(
        "application/zip",
        "application/x-zip-compressed",
        "application/x-tar",
        "application/gzip",
        "application/x-gzip",
        "application/x-bzip2",
        "application/x-xz",
        "application/x-7z-compressed",
        "application/x-rar-compressed",
        "application/vnd.rar",
        "application/java-archive",
        "application/zstd",
    )

    private val CODE_TYPES = setOf(
        "application/json",
        "text/json",
        "application/xml",
        "application/javascript",
        "application/x-javascript",
        "application/typescript",
        "application/x-sh",
        "application/x-shellscript",
        "application/x-python-code",
        "application/x-yaml",
        "application/yaml",
        "application/toml",
        "text/html",
        "text/css",
        "text/xml",
        "text/yaml",
    )

    private val EXTENSION_TYPES = mapOf(
        "3gp" to "video/3gpp",
        "7z" to "application/x-7z-compressed",
        "aac" to "audio/aac",
        "amr" to "audio/amr",
        "apk" to "application/vnd.android.package-archive",
        "avif" to "image/avif",
        "avi" to "video/x-msvideo",
        "bash" to "application/x-sh",
        "bmp" to "image/bmp",
        "bz2" to "application/x-bzip2",
        "c" to "text/x-c",
        "cc" to "text/x-c++",
        "cpp" to "text/x-c++",
        "cs" to "text/x-csharp",
        "css" to "text/css",
        "csv" to "text/csv",
        "cxx" to "text/x-c++",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "epub" to "application/epub+zip",
        "flac" to "audio/flac",
        "flv" to "video/x-flv",
        "gif" to "image/gif",
        "go" to "text/x-go",
        "gradle" to "text/x-kotlin",
        "gz" to "application/gzip",
        "h" to "text/x-c",
        "heic" to "image/heic",
        "heif" to "image/heif",
        "hpp" to "text/x-c++",
        "htm" to "text/html",
        "html" to "text/html",
        "ico" to "image/vnd.microsoft.icon",
        "jar" to "application/java-archive",
        "java" to "text/x-java-source",
        "jpe" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "jpg" to "image/jpeg",
        "js" to "application/javascript",
        "json" to "application/json",
        "jsx" to "text/jsx",
        "kt" to "text/x-kotlin",
        "kts" to "text/x-kotlin",
        "log" to "text/plain",
        "m2ts" to "video/mp2t",
        "m4a" to "audio/mp4",
        "m4v" to "video/mp4",
        "markdown" to "text/markdown",
        "md" to "text/markdown",
        "mid" to "audio/midi",
        "midi" to "audio/midi",
        "mkv" to "video/x-matroska",
        "mov" to "video/quicktime",
        "mp3" to "audio/mpeg",
        "mp4" to "video/mp4",
        "mpeg" to "video/mpeg",
        "mpg" to "video/mpeg",
        "odp" to "application/vnd.oasis.opendocument.presentation",
        "ods" to "application/vnd.oasis.opendocument.spreadsheet",
        "odt" to "application/vnd.oasis.opendocument.text",
        "oga" to "audio/ogg",
        "ogg" to "audio/ogg",
        "opus" to "audio/opus",
        "pdf" to "application/pdf",
        "php" to "text/x-php",
        "png" to "image/png",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "properties" to "text/x-properties",
        "py" to "text/x-python",
        "rar" to "application/vnd.rar",
        "rb" to "text/x-ruby",
        "rs" to "text/x-rust",
        "rtf" to "application/rtf",
        "scss" to "text/x-scss",
        "sh" to "application/x-sh",
        "sql" to "text/x-sql",
        "svg" to "image/svg+xml",
        "swift" to "text/x-swift",
        "tar" to "application/x-tar",
        "text" to "text/plain",
        "tgz" to "application/gzip",
        "tif" to "image/tiff",
        "tiff" to "image/tiff",
        "toml" to "application/toml",
        "ts" to "video/mp2t",
        "tsv" to "text/tab-separated-values",
        "tsx" to "text/tsx",
        "txt" to "text/plain",
        "wav" to "audio/wav",
        "webm" to "video/webm",
        "webp" to "image/webp",
        "wma" to "audio/x-ms-wma",
        "wmv" to "video/x-ms-wmv",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "xml" to "text/xml",
        "xz" to "application/x-xz",
        "yaml" to "application/yaml",
        "yml" to "application/yaml",
        "zip" to "application/zip",
        "zsh" to "application/x-sh",
        "zst" to "application/zstd",
    )
}
