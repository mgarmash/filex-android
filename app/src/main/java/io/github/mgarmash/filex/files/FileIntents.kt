package io.github.mgarmash.filex.files

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

object FileIntents {
    fun view(context: Context, file: File, mimeType: String?, edit: Boolean): Intent {
        val uri = contentUri(context, file)
        return Intent(if (edit) Intent.ACTION_EDIT else Intent.ACTION_VIEW)
            .setDataAndType(uri, FileTypes.resolveMimeType(file.name, mimeType))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .addFlags(if (edit) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
    }

    fun share(context: Context, file: File, mimeType: String?): Intent {
        val uri = contentUri(context, file)
        return Intent(Intent.ACTION_SEND)
            .setType(FileTypes.resolveMimeType(file.name, mimeType))
            .putExtra(Intent.EXTRA_STREAM, uri)
            .putExtra(Intent.EXTRA_TITLE, file.name)
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            .withClipData(context, uri, file.name)
    }

    fun chooser(target: Intent, title: CharSequence?): Intent {
        val grantFlags = target.flags and
            (Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        return Intent.createChooser(target, title)
            .addFlags(grantFlags)
            .also { chooser -> chooser.clipData = target.clipData }
    }

    private fun contentUri(context: Context, file: File): Uri =
        FileProvider.getUriForFile(context, context.packageName + ".files", File(file.absolutePath))

    private fun Intent.withClipData(context: Context, uri: Uri, label: String): Intent {
        clipData = ClipData.newUri(context.contentResolver, label, uri)
        return this
    }
}
