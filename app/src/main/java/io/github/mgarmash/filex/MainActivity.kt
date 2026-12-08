package io.github.mgarmash.filex

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import io.github.mgarmash.filex.ui.shell.FilexRoot
import io.github.mgarmash.filex.ui.theme.FilexTheme

class MainActivity : ComponentActivity() {
    private val deepLinkIntent = mutableStateOf<Intent?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        deepLinkIntent.value = intent
        enableEdgeToEdge()
        setContent {
            FilexTheme {
                FilexRoot(
                    container = (application as FilexApp).container,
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
