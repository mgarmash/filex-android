package io.github.mgarmash.filex

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.ui.Modifier
import io.github.mgarmash.filex.ui.shell.FilexRoot
import io.github.mgarmash.filex.ui.theme.FilexTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            FilexTheme {
                FilexRoot(
                    container = (application as FilexApp).container,
                    modifier = Modifier.fillMaxSize(),
                )
            }
        }
    }
}
