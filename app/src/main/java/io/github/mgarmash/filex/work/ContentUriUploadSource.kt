package io.github.mgarmash.filex.work

import android.content.ContentResolver
import android.net.Uri
import io.github.mgarmash.filex.api.upload.UploadSource
import java.io.EOFException
import java.io.IOException
import java.io.InputStream

/** A seekable, independently reopenable [UploadSource] backed by a content URI descriptor. */
class ContentUriUploadSource(
    private val resolver: ContentResolver,
    private val uri: Uri,
    override val size: Long,
) : UploadSource {
    override fun openAt(offset: Long): InputStream {
        require(offset in 0..size) { "offset $offset is outside the source size $size" }
        val descriptor = resolver.openFileDescriptor(uri, "r")
            ?: throw IOException("cannot open $uri for upload")
        val input = android.os.ParcelFileDescriptor.AutoCloseInputStream(descriptor)
        try {
            var remaining = offset
            while (remaining > 0) {
                var skipped = input.skip(remaining)
                if (skipped <= 0L) {
                    if (input.read() < 0) throw EOFException("$uri ended before offset $offset")
                    skipped = 1L
                }
                remaining -= skipped
            }
            return object : InputStream() {
                override fun read(): Int = input.read()
                override fun read(buffer: ByteArray, byteOffset: Int, byteCount: Int): Int =
                    input.read(buffer, byteOffset, byteCount)
                override fun close() {
                    input.close()
                }
            }
        } catch (error: Throwable) {
            input.close()
            throw error
        }
    }
}
