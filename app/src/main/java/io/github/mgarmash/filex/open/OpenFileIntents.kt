package io.github.mgarmash.filex.open

import android.content.ClipData
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import io.github.mgarmash.filex.MainActivity
import io.github.mgarmash.filex.work.OpenFileAction
import io.github.mgarmash.filex.work.OpenFileRequest
import java.io.File

object OpenFileIntents {
    const val ACTION_OPEN_PREVIEW = "io.github.mgarmash.filex.action.OPEN_PREVIEW"
    private const val EXTRA_FILE_PATH = "io.github.mgarmash.filex.extra.OPEN_FILE_PATH"
    private const val EXTRA_MIME_TYPE = "io.github.mgarmash.filex.extra.OPEN_MIME_TYPE"
    private const val EXTRA_EDIT = "io.github.mgarmash.filex.extra.OPEN_EDIT"
    private const val EXTRA_ACTION = "io.github.mgarmash.filex.extra.OPEN_ACTION"
    private const val EXTRA_FORCE_EXTERNAL = "io.github.mgarmash.filex.extra.OPEN_FORCE_EXTERNAL"

    fun activityIntent(context: Context, request: OpenFileRequest): Intent =
        Intent(context, OpenFileActivity::class.java).apply {
            putExtra(EXTRA_FILE_PATH, request.file.absolutePath)
            putExtra(EXTRA_MIME_TYPE, request.mimeType)
            putExtra(EXTRA_EDIT, request.action == OpenFileAction.EDIT)
            putExtra(EXTRA_ACTION, request.action.name)
            putExtra(EXTRA_FORCE_EXTERNAL, request.forceExternal)
        }

    fun mainActivityIntent(context: Context, request: OpenFileRequest): Intent =
        Intent(context, MainActivity::class.java).apply {
            action = ACTION_OPEN_PREVIEW
            putExtra(EXTRA_FILE_PATH, request.file.absolutePath)
            putExtra(EXTRA_MIME_TYPE, request.mimeType)
            putExtra(EXTRA_EDIT, request.action == OpenFileAction.EDIT)
            putExtra(EXTRA_ACTION, request.action.name)
            putExtra(EXTRA_FORCE_EXTERNAL, request.forceExternal)
        }

    fun requestFrom(intent: Intent): OpenFileRequest? {
        val path = intent.getStringExtra(EXTRA_FILE_PATH)?.takeUnless { it.isBlank() } ?: return null
        val edit = intent.getBooleanExtra(EXTRA_EDIT, false)
        val action = when (intent.getStringExtra(EXTRA_ACTION)) {
            OpenFileAction.EDIT.name -> OpenFileAction.EDIT
            OpenFileAction.SHARE.name -> OpenFileAction.SHARE
            OpenFileAction.VIEW.name -> OpenFileAction.VIEW
            else -> if (edit) OpenFileAction.EDIT else OpenFileAction.VIEW
        }
        return OpenFileRequest(
            file = File(path),
            mimeType = intent.getStringExtra(EXTRA_MIME_TYPE),
            action = action,
            forceExternal = intent.getBooleanExtra(EXTRA_FORCE_EXTERNAL, false),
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
            putExtra(Intent.EXTRA_TITLE, file.name)
            clipData = ClipData.newUri(context.contentResolver, file.name, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
    }

    fun chooser(target: Intent, title: CharSequence?): Intent {
        val grantFlags = target.flags and
            (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        return Intent.createChooser(target, title).apply {
            addFlags(grantFlags)
            clipData = target.clipData
        }
    }

    private fun providerUri(context: Context, file: File) =
        FileProvider.getUriForFile(context, context.packageName + ".files", file)
}
