package io.github.mgarmash.filex

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.mgarmash.filex.data.settings.Theme as AppTheme
import io.github.mgarmash.filex.ui.shell.FilexRoot
import io.github.mgarmash.filex.ui.theme.FilexTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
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
                FilexRoot(
                    container = container,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
