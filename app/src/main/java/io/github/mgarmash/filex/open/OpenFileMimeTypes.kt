package io.github.mgarmash.filex.open

import java.util.Locale

data class ResolvedMimeType(
    val value: String,
    val source: MimeTypeSource,
)

enum class MimeTypeSource { SERVER, EXTENSION, FALLBACK }

object OpenFileMimeTypes {
    const val GENERIC_BINARY = "application/octet-stream"
    private const val WILDCARD = "*/*"

    fun resolve(serverMimeType: String?, fileName: String): ResolvedMimeType {
        val server = normalize(serverMimeType)
        if (server != null && !isGeneric(server)) {
            return ResolvedMimeType(server, MimeTypeSource.SERVER)
        }
        val extension = extensionOf(fileName)
        val byExtension = extension?.let { EXTENSION_TYPES[it] }
        if (byExtension != null) {
            return ResolvedMimeType(byExtension, MimeTypeSource.EXTENSION)
        }
        return ResolvedMimeType(server ?: GENERIC_BINARY, MimeTypeSource.FALLBACK)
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

    private val EXTENSION_TYPES = mapOf(
        "3gp" to "video/3gpp",
        "7z" to "application/x-7z-compressed",
        "aac" to "audio/aac",
        "apk" to "application/vnd.android.package-archive",
        "avif" to "image/avif",
        "avi" to "video/x-msvideo",
        "bmp" to "image/bmp",
        "bz2" to "application/x-bzip2",
        "css" to "text/css",
        "csv" to "text/csv",
        "doc" to "application/msword",
        "docx" to "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "epub" to "application/epub+zip",
        "flac" to "audio/flac",
        "gif" to "image/gif",
        "gz" to "application/gzip",
        "heic" to "image/heic",
        "heif" to "image/heif",
        "htm" to "text/html",
        "html" to "text/html",
        "ico" to "image/vnd.microsoft.icon",
        "jar" to "application/java-archive",
        "jpe" to "image/jpeg",
        "jpeg" to "image/jpeg",
        "jpg" to "image/jpeg",
        "json" to "application/json",
        "log" to "text/plain",
        "m4a" to "audio/mp4",
        "m4v" to "video/mp4",
        "markdown" to "text/markdown",
        "md" to "text/markdown",
        "mkv" to "video/x-matroska",
        "mov" to "video/quicktime",
        "mp3" to "audio/mpeg",
        "mp4" to "video/mp4",
        "mpeg" to "video/mpeg",
        "mpg" to "video/mpeg",
        "odp" to "application/vnd.oasis.opendocument.presentation",
        "ods" to "application/vnd.oasis.opendocument.spreadsheet",
        "odt" to "application/vnd.oasis.opendocument.text",
        "ogg" to "audio/ogg",
        "opus" to "audio/opus",
        "pdf" to "application/pdf",
        "png" to "image/png",
        "ppt" to "application/vnd.ms-powerpoint",
        "pptx" to "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "rar" to "application/vnd.rar",
        "rtf" to "application/rtf",
        "svg" to "image/svg+xml",
        "tar" to "application/x-tar",
        "text" to "text/plain",
        "tif" to "image/tiff",
        "tiff" to "image/tiff",
        "ts" to "video/mp2t",
        "txt" to "text/plain",
        "wav" to "audio/wav",
        "webm" to "video/webm",
        "webp" to "image/webp",
        "wma" to "audio/x-ms-wma",
        "xls" to "application/vnd.ms-excel",
        "xlsx" to "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "xml" to "text/xml",
        "xz" to "application/x-xz",
        "zip" to "application/zip",
    )
}
