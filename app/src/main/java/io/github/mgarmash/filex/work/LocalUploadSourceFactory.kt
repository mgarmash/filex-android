package io.github.mgarmash.filex.work

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import io.github.mgarmash.filex.api.upload.FileUploadSource
import io.github.mgarmash.filex.api.upload.UploadSource
import io.github.mgarmash.filex.data.db.TransferRow
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** The seekable payload and stable identity handed to the resumable uploader. */
data class PreparedUploadSource(
    val source: UploadSource,
    val localId: String,
    val mtime: Long,
    val cachedCopy: File?,
)

/** Chooses a direct seekable content descriptor or stages non-seekable content in the upload cache. */
class LocalUploadSourceFactory(
    private val context: Context,
) {
    fun prepare(row: TransferRow): PreparedUploadSource {
        val raw = row.localUri
        val file = when {
            raw.startsWith("/") -> File(raw)
            raw.startsWith("file://") -> Uri.parse(raw).path?.let(::File)
            else -> null
        }
        if (file != null) {
            if (!file.isFile) throw IOException("upload source file is missing")
            return PreparedUploadSource(FileUploadSource(file), file.absolutePath, file.lastModified(), null)
        }

        val uri = Uri.parse(raw)
        val resolver = context.contentResolver
        val statSize = runCatching {
            resolver.openFileDescriptor(uri, "r")?.use { it.statSize }
        }.getOrNull() ?: -1L
        if (statSize >= 0 && (row.size <= 0 || statSize == row.size)) {
            return PreparedUploadSource(
                source = ContentUriUploadSource(resolver, uri, statSize),
                localId = uri.toString(),
                mtime = row.createdAt,
                cachedCopy = null,
            )
        }

        val copy = copyToUploadCache(row, uri)
        return PreparedUploadSource(
            source = FileUploadSource(copy),
            localId = copy.absolutePath,
            mtime = copy.lastModified(),
            cachedCopy = copy,
        )
    }

    private fun copyToUploadCache(row: TransferRow, uri: Uri): File {
        val uploadDir = File(context.cacheDir, "upload").apply { mkdirs() }
        val destination = File(uploadDir, row.id.toString())
        if (destination.isFile && (row.size <= 0 || destination.length() == row.size)) return destination

        val temp = File(uploadDir, TransferFileNames.partialName(row.id))
        context.contentResolver.openInputStream(uri)?.use { input ->
            copyStream(input, temp)
        } ?: throw IOException("cannot open upload source")
        if (row.size > 0 && temp.length() != row.size) {
            temp.delete()
            throw IOException("upload source size changed while copying it")
        }
        Files.move(temp.toPath(), destination.toPath(), StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
        destination.setLastModified(row.createdAt)
        return destination
    }

    private fun copyStream(input: InputStream, destination: File) {
        destination.parentFile?.mkdirs()
        FileOutputStream(destination).channel.use { channel ->
            val output = java.nio.channels.Channels.newOutputStream(channel)
            val buffer = ByteArray(COPY_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                if (read == 0) throw IOException("upload source made no progress while copying")
                output.write(buffer, 0, read)
            }
            output.flush()
            channel.force(true)
        }
    }

    fun cachedCopyFor(row: TransferRow): File = File(File(context.cacheDir, "upload"), row.id.toString())

    companion object {
        private const val COPY_BUFFER_SIZE = 64 * 1024
    }
}

object TransferFileNames {
    fun partialName(id: Long): String = ".filex-part-$id"
}
