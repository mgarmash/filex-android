package io.github.mgarmash.filex.open

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import io.github.mgarmash.filex.work.OpenFileRequest
import java.io.File

object OpenFileIntents {
    private const val EXTRA_FILE_PATH = "io.github.mgarmash.filex.extra.OPEN_FILE_PATH"
    private const val EXTRA_MIME_TYPE = "io.github.mgarmash.filex.extra.OPEN_MIME_TYPE"
    private const val EXTRA_EDIT = "io.github.mgarmash.filex.extra.OPEN_EDIT"

    fun activityIntent(context: Context, request: OpenFileRequest): Intent =
        Intent(context, OpenFileActivity::class.java).apply {
            putExtra(EXTRA_FILE_PATH, request.file.absolutePath)
            putExtra(EXTRA_MIME_TYPE, request.mimeType)
            putExtra(EXTRA_EDIT, request.edit)
        }

    fun requestFrom(intent: Intent): OpenFileRequest? {
        val path = intent.getStringExtra(EXTRA_FILE_PATH)?.takeUnless { it.isBlank() } ?: return null
        return OpenFileRequest(
            file = File(path),
            mimeType = intent.getStringExtra(EXTRA_MIME_TYPE),
            edit = intent.getBooleanExtra(EXTRA_EDIT, false),
        )
    }

    fun viewIntent(context: Context, file: File, mimeType: String, edit: Boolean): Intent {
        val uri = providerUri(context, file)
        return Intent(if (edit) Intent.ACTION_EDIT else Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeType)
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (edit) addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
    }

    fun shareIntent(context: Context, file: File, mimeType: String): Intent {
        val uri = providerUri(context, file)
        return Intent(Intent.ACTION_SEND).apply {
            type = mimeType
            putExtra(Intent.EXTRA_STREAM, uri)
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    private fun providerUri(context: Context, file: File) =
        FileProvider.getUriForFile(context, context.packageName + ".files", file)
}
