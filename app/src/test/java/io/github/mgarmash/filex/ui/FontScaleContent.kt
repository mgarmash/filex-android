package io.github.mgarmash.filex.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Density
import io.github.mgarmash.filex.ui.theme.FilexTheme

@Composable
fun FontScale2Content(content: @Composable () -> Unit) {
    FilexTheme {
        val density = LocalDensity.current
        CompositionLocalProvider(
            LocalDensity provides Density(density = density.density, fontScale = 2f),
        ) {
            content()
        }
    }
}
