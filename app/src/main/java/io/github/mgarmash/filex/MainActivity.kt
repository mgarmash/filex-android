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
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mgarmash.filex.data.settings.Theme as AppTheme
import io.github.mgarmash.filex.ui.shell.FilexRoot
import io.github.mgarmash.filex.ui.theme.FilexTheme
import io.github.mgarmash.filex.files.FileIntents
import io.github.mgarmash.filex.work.OpenFileAction
import io.github.mgarmash.filex.work.OpenFileRequest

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
    val target = when (request.action) {
        OpenFileAction.VIEW -> FileIntents.view(context, request.file, request.mimeType, edit = false)
        OpenFileAction.EDIT -> FileIntents.view(context, request.file, request.mimeType, edit = true)
        OpenFileAction.SHARE -> FileIntents.share(context, request.file, request.mimeType)
    }
    val canHandle = context.packageManager.queryIntentActivities(target, PackageManager.MATCH_DEFAULT_ONLY).isNotEmpty()
    if (!canHandle) {
        val message = if (request.action == OpenFileAction.SHARE) R.string.share_error else R.string.open_error
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
        return
    }
    val chooserTitle = if (request.action == OpenFileAction.SHARE) {
        context.getString(R.string.share_file_chooser_title)
    } else {
        null
    }
    try {
        context.startActivity(FileIntents.chooser(target, chooserTitle))
    } catch (error: ActivityNotFoundException) {
        val message = if (request.action == OpenFileAction.SHARE) R.string.share_error else R.string.open_error
        Toast.makeText(context, message, Toast.LENGTH_LONG).show()
    }
}
