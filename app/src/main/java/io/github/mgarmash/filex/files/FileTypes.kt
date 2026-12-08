package io.github.mgarmash.filex.files

import java.util.Locale

enum class FileTypeFamily {
    IMAGE,
    VIDEO,
    AUDIO,
    PDF,
    TEXT_DOCUMENT,
    SPREADSHEET,
    PRESENTATION,
    ARCHIVE,
    CODE,
    APK,
    UNKNOWN,
}

object FileTypes {
    const val GENERIC_MIME_TYPE = "application/octet-stream"

    fun resolveMimeType(fileName: String, serverMimeType: String?): String {
        val server = normalizeMimeType(serverMimeType)
        val extensionMime = extensionMimeTypes[extension(fileName)]
        if (extensionMime != null && (server == null || server in lowConfidenceMimeTypes)) {
            return extensionMime
        }
        return server ?: extensionMime ?: GENERIC_MIME_TYPE
    }

    fun family(fileName: String, mimeType: String?): FileTypeFamily =
        familyForMime(resolveMimeType(fileName, mimeType))

    private fun familyForMime(mimeType: String): FileTypeFamily = when {
        mimeType == "application/vnd.android.package-archive" -> FileTypeFamily.APK
        mimeType == "application/pdf" -> FileTypeFamily.PDF
        mimeType in spreadsheetMimeTypes -> FileTypeFamily.SPREADSHEET
        mimeType in presentationMimeTypes -> FileTypeFamily.PRESENTATION
        mimeType in documentMimeTypes -> FileTypeFamily.TEXT_DOCUMENT
        mimeType.startsWith("image/") -> FileTypeFamily.IMAGE
        mimeType.startsWith("video/") -> FileTypeFamily.VIDEO
        mimeType.startsWith("audio/") -> FileTypeFamily.AUDIO
        mimeType in archiveMimeTypes -> FileTypeFamily.ARCHIVE
        mimeType in codeMimeTypes || mimeType.startsWith("text/x-") -> FileTypeFamily.CODE
        mimeType.startsWith("text/") -> FileTypeFamily.TEXT_DOCUMENT
        else -> FileTypeFamily.UNKNOWN
    }

    private fun normalizeMimeType(mimeType: String?): String? = mimeType
        ?.substringBefore(';')
        ?.trim()
        ?.lowercase(Locale.ROOT)
        ?.takeIf { it.isNotEmpty() }

    private fun extension(fileName: String): String =
        fileName.substringAfterLast('.', "").lowercase(Locale.ROOT)

    private val lowConfidenceMimeTypes = setOf(
        GENERIC_MIME_TYPE,
        "binary/octet-stream",
        "application/x-unknown-content-type",
        "text/plain",
        "application/zip",
    )

    private val documentMimeTypes = setOf(
        "application/msword",
        "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
        "application/vnd.oasis.opendocument.text",
        "application/rtf",
        "application/epub+zip",
        "text/rtf",
        "text/markdown",
    )

    private val spreadsheetMimeTypes = setOf(
        "application/vnd.ms-excel",
        "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
        "application/vnd.oasis.opendocument.spreadsheet",
        "text/csv",
        "text/tab-separated-values",
    )

    private val presentationMimeTypes = setOf(
        "application/vnd.ms-powerpoint",
        "application/vnd.openxmlformats-officedocument.presentationml.presentation",
        "application/vnd.oasis.opendocument.presentation",
    )

    private val archiveMimeTypes = setOf(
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

    private val codeMimeTypes = setOf(
        "application/json",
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

    private val extensionMimeTypes = buildMap {
        put("jpg", "image/jpeg")
        put("jpeg", "image/jpeg")
        put("png", "image/png")
        put("gif", "image/gif")
        put("webp", "image/webp")
        put("bmp", "image/bmp")
        put("heic", "image/heic")
        put("heif", "image/heif")
        put("avif", "image/avif")
        put("svg", "image/svg+xml")
        put("ico", "image/x-icon")
        put("tif", "image/tiff")
        put("tiff", "image/tiff")

        put("mp4", "video/mp4")
        put("mkv", "video/x-matroska")
        put("webm", "video/webm")
        put("mov", "video/quicktime")
        put("avi", "video/x-msvideo")
        put("m4v", "video/x-m4v")
        put("mpg", "video/mpeg")
        put("mpeg", "video/mpeg")
        put("3gp", "video/3gpp")
        put("ts", "video/mp2t")
        put("m2ts", "video/mp2t")
        put("wmv", "video/x-ms-wmv")
        put("flv", "video/x-flv")

        put("mp3", "audio/mpeg")
        put("m4a", "audio/mp4")
        put("aac", "audio/aac")
        put("flac", "audio/flac")
        put("ogg", "audio/ogg")
        put("oga", "audio/ogg")
        put("opus", "audio/opus")
        put("wav", "audio/wav")
        put("wma", "audio/x-ms-wma")
        put("amr", "audio/amr")
        put("mid", "audio/midi")
        put("midi", "audio/midi")

        put("pdf", "application/pdf")
        put("txt", "text/plain")
        put("md", "text/markdown")
        put("markdown", "text/markdown")
        put("log", "text/plain")
        put("rtf", "application/rtf")
        put("doc", "application/msword")
        put("docx", "application/vnd.openxmlformats-officedocument.wordprocessingml.document")
        put("odt", "application/vnd.oasis.opendocument.text")
        put("epub", "application/epub+zip")

        put("csv", "text/csv")
        put("tsv", "text/tab-separated-values")
        put("xls", "application/vnd.ms-excel")
        put("xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
        put("ods", "application/vnd.oasis.opendocument.spreadsheet")

        put("ppt", "application/vnd.ms-powerpoint")
        put("pptx", "application/vnd.openxmlformats-officedocument.presentationml.presentation")
        put("odp", "application/vnd.oasis.opendocument.presentation")

        put("zip", "application/zip")
        put("jar", "application/java-archive")
        put("tar", "application/x-tar")
        put("gz", "application/gzip")
        put("tgz", "application/gzip")
        put("bz2", "application/x-bzip2")
        put("xz", "application/x-xz")
        put("7z", "application/x-7z-compressed")
        put("rar", "application/vnd.rar")
        put("zst", "application/zstd")

        put("c", "text/x-c")
        put("cc", "text/x-c++")
        put("cpp", "text/x-c++")
        put("cxx", "text/x-c++")
        put("h", "text/x-c")
        put("hpp", "text/x-c++")
        put("cs", "text/x-csharp")
        put("go", "text/x-go")
        put("rs", "text/x-rust")
        put("py", "text/x-python")
        put("js", "application/javascript")
        put("jsx", "text/jsx")
        put("ts", "application/typescript")
        put("tsx", "text/tsx")
        put("java", "text/x-java-source")
        put("kt", "text/x-kotlin")
        put("kts", "text/x-kotlin")
        put("swift", "text/x-swift")
        put("rb", "text/x-ruby")
        put("php", "text/x-php")
        put("sh", "application/x-sh")
        put("bash", "application/x-sh")
        put("zsh", "application/x-sh")
        put("sql", "text/x-sql")
        put("html", "text/html")
        put("htm", "text/html")
        put("css", "text/css")
        put("scss", "text/x-scss")
        put("xml", "application/xml")
        put("json", "application/json")
        put("yaml", "application/yaml")
        put("yml", "application/yaml")
        put("toml", "application/toml")
        put("gradle", "text/x-kotlin")
        put("properties", "text/x-properties")

        put("apk", "application/vnd.android.package-archive")
    }
}
