package io.github.mgarmash.filex.open

import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.lifecycleScope
import io.github.mgarmash.filex.R
import io.github.mgarmash.filex.ui.theme.FilexTheme
import io.github.mgarmash.filex.work.OpenFileRequest
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class OpenFileActivity : ComponentActivity() {
    private var saveRequest: OpenFileRequest? = null
    private val saveLauncher = registerForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        saveToDestination(uri)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val request = OpenFileIntents.requestFrom(intent)
        if (request == null || !isSupportedOpenPath(request.file)) {
            finish()
            return
        }
        if (!request.file.isFile) {
            showFailure(OpenFailure(request, null, OpenFailureReason.FILE_MISSING))
            return
        }

        val resolved = OpenFileMimeTypes.resolve(request.mimeType, request.file.name)
        val open = try {
            OpenFileIntents.viewIntent(this, request.file, resolved.value, request.edit)
        } catch (_: IllegalArgumentException) {
            finish()
            return
        }
        val hasHandler = packageManager.queryIntentActivities(open, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
        val launch = if (hasHandler) {
            Intent.createChooser(open, null).apply {
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                if (request.edit) addFlags(Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
                clipData = open.clipData
            }
        } else {
            open
        }
        try {
            startActivity(launch)
            finish()
        } catch (_: ActivityNotFoundException) {
            val reason = if (resolved.source == MimeTypeSource.FALLBACK) {
                OpenFailureReason.UNKNOWN_TYPE
            } else {
                OpenFailureReason.NO_HANDLER
            }
            showFailure(OpenFailure(request, resolved.value, reason))
        }
    }

    private fun showFailure(failure: OpenFailure) {
        setContent {
            FilexTheme {
                OpenFailureDialog(
                    failure = failure,
                    onShare = { share(failure) },
                    onSave = {
                        saveRequest = failure.request
                        saveLauncher.launch(failure.request.file.name)
                    },
                    onClose = { finish() },
                )
            }
        }
    }

    private fun share(failure: OpenFailure) {
        val mimeType = failure.mimeType ?: OpenFileMimeTypes.resolve(failure.request.mimeType, failure.request.file.name).value
        val share = OpenFileIntents.shareIntent(this, failure.request.file, mimeType)
        val chooser = Intent.createChooser(share, getString(R.string.share)).apply {
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            clipData = share.clipData
        }
        try {
            startActivity(chooser)
            finish()
        } catch (_: ActivityNotFoundException) {
            Toast.makeText(this, R.string.action_failed, Toast.LENGTH_LONG).show()
        }
    }

    private fun saveToDestination(uri: Uri?) {
        val request = saveRequest
        saveRequest = null
        if (uri == null || request == null) return
        lifecycleScope.launch {
            val saved = copyToDestination(request.file, uri)
            Toast.makeText(
                this@OpenFileActivity,
                if (saved) R.string.file_saved else R.string.file_save_failed,
                Toast.LENGTH_LONG,
            ).show()
            if (saved) finish()
        }
    }

    private suspend fun copyToDestination(file: File, destination: Uri): Boolean = withContext(Dispatchers.IO) {
        if (!file.isFile) return@withContext false
        runCatching {
            contentResolver.openOutputStream(destination, "wt")?.use { output ->
                file.inputStream().use { input -> input.copyTo(output) }
            } != null
        }.getOrDefault(false)
    }

    private fun isSupportedOpenPath(file: File): Boolean {
        val canonical = runCatching { file.canonicalFile }.getOrNull() ?: return false
        val roots = listOf(File(cacheDir, "open"), File(filesDir, "pins"))
        return roots.any { root ->
            val rootPath = runCatching { root.canonicalFile.path }.getOrNull() ?: return@any false
            canonical.path.startsWith(rootPath + File.separator)
        }
    }
}

private enum class OpenFailureReason { FILE_MISSING, UNKNOWN_TYPE, NO_HANDLER }

private data class OpenFailure(
    val request: OpenFileRequest,
    val mimeType: String?,
    val reason: OpenFailureReason,
)

@Composable
private fun OpenFailureDialog(
    failure: OpenFailure,
    onShare: () -> Unit,
    onSave: () -> Unit,
    onClose: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onClose,
        title = { Text(stringResource(R.string.open_failed_title_format, failure.request.file.name)) },
        text = {
            Text(
                when (failure.reason) {
                    OpenFailureReason.FILE_MISSING -> stringResource(R.string.open_file_missing)
                    OpenFailureReason.UNKNOWN_TYPE -> stringResource(R.string.open_unknown_type)
                    OpenFailureReason.NO_HANDLER -> stringResource(
                        R.string.open_no_handler_format,
                        failure.mimeType ?: OpenFileMimeTypes.GENERIC_BINARY,
                    )
                },
            )
        },
        confirmButton = {
            Column(horizontalAlignment = Alignment.End) {
                if (failure.reason != OpenFailureReason.FILE_MISSING) {
                    TextButton(onClick = onShare) { Text(stringResource(R.string.share)) }
                    TextButton(onClick = onSave) { Text(stringResource(R.string.save_to_device)) }
                }
                TextButton(onClick = onClose) { Text(stringResource(R.string.close)) }
            }
        },
    )
}
