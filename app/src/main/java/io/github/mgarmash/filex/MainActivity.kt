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
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.core.content.FileProvider
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mgarmash.filex.data.settings.Theme as AppTheme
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
            val container = (application as FilexApp).container
            val theme by container.settingsStore.theme.collectAsStateWithLifecycle(initialValue = AppTheme.SYSTEM)
            val systemDark = isSystemInDarkTheme()
            FilexTheme(
                darkTheme = when (theme) {
                    AppTheme.SYSTEM -> systemDark
                    AppTheme.LIGHT -> false
                    AppTheme.DARK -> true
                },
            ) {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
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
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLinkIntent.value = intent
    }
}

private fun openDownloadedFile(context: Context, request: OpenFileRequest) {
    val uri = FileProvider.getUriForFile(context, context.packageName + ".files", File(request.file.absolutePath))
    val view = Intent(if (request.edit) Intent.ACTION_EDIT else Intent.ACTION_VIEW)
        .setDataAndType(uri, request.mimeType ?: "application/octet-stream")
        .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        .addFlags(if (request.edit) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0)
    val canOpen = context.packageManager.queryIntentActivities(view, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
    if (!canOpen) {
        Toast.makeText(context, R.string.open_error, Toast.LENGTH_LONG).show()
        return
    }
    try {
        context.startActivity(
            Intent.createChooser(view, null)
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                .addFlags(if (request.edit) Intent.FLAG_GRANT_WRITE_URI_PERMISSION else 0),
        )
    } catch (error: ActivityNotFoundException) {
        Toast.makeText(context, R.string.open_error, Toast.LENGTH_LONG).show()
    }
}
