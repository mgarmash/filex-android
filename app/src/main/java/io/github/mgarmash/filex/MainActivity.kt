package io.github.mgarmash.filex

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.core.content.FileProvider
import io.github.mgarmash.filex.ui.shell.FilexRoot
import io.github.mgarmash.filex.ui.theme.FilexTheme
import io.github.mgarmash.filex.work.OpenFileRequest
import java.io.File

class MainActivity : ComponentActivity() {
    private val deepLinkIntent = mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deepLinkIntent.value = intent
        enableEdgeToEdge()
        setContent {
            FilexTheme {
                val container = (application as FilexApp).container
                LaunchedEffect(container.openFileBus) {
                    container.openFileBus.requests.collect { request ->
                        openDownloadedFile(this@MainActivity, request)
                    }
                }
                FilexRoot(
                    container = container,
                    deepLinkIntent = deepLinkIntent.value,
                    onDeepLinkConsumed = {
                        deepLinkIntent.value = null
                        setIntent(Intent())
                    },
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLinkIntent.value = intent
    }
}

private fun openDownloadedFile(context: Context, request: OpenFileRequest) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", File(request.file.absolutePath))
    val view = Intent(Intent.ACTION_VIEW)
        .setDataAndType(uri, request.mimeType ?: "application/octet-stream")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    val canOpen = context.packageManager.queryIntentActivities(view, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
    if (!canOpen) {
        Toast.makeText(context, R.string.open_error, Toast.LENGTH_LONG).show()
        return
    }
    try {
        context.startActivity(Intent.createChooser(view, null).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION))
    } catch (error: ActivityNotFoundException) {
        Toast.makeText(context, R.string.open_error, Toast.LENGTH_LONG).show()
    }
}
