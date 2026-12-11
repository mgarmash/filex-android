package io.github.mgarmash.filex

import android.content.Intent
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mgarmash.filex.data.settings.Theme as AppTheme
import io.github.mgarmash.filex.open.OpenFileIntents
import io.github.mgarmash.filex.ui.shell.FilexRoot
import io.github.mgarmash.filex.ui.theme.FilexTheme

class MainActivity : AppCompatActivity() {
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
                            startActivity(OpenFileIntents.activityIntent(this@MainActivity, request))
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
