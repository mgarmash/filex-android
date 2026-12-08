package io.github.mgarmash.filex.ui.onboarding

import androidx.compose.material3.ColorScheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.test.junit4.v2.createComposeRule
import io.github.mgarmash.filex.ui.theme.FilexTheme
import java.util.Locale
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class OnboardingContrastTest {
    @get:Rule
    val composeRule = createComposeRule()

    @Test
    fun lightThemeOnboardingColorsMeetWcagAa() {
        assertOnboardingColorsMeetWcagAa(darkTheme = false)
    }

    @Test
    fun darkThemeOnboardingColorsMeetWcagAa() {
        assertOnboardingColorsMeetWcagAa(darkTheme = true)
    }

    private fun assertOnboardingColorsMeetWcagAa(darkTheme: Boolean) {
        var colors: ColorScheme? = null
        composeRule.setContent {
            FilexTheme(darkTheme = darkTheme) {
                colors = MaterialTheme.colorScheme
            }
        }
        composeRule.waitForIdle()

        val scheme = requireNotNull(colors)
        assertContrast(scheme.onBackground, scheme.background, "root content color on the app background")
        assertContrast(scheme.onSurface, scheme.background, "primary text on the app background")
        assertContrast(scheme.onSurfaceVariant, scheme.background, "field labels, secondary text and control outlines")
        assertContrast(scheme.error, scheme.background, "error text on the app background")
        assertContrast(scheme.primary, scheme.background, "text buttons and progress on the app background")
        assertContrast(scheme.onPrimary, scheme.primary, "filled button text")
        val disabledButtonContainer = scheme.onSurface.copy(alpha = 0.12f).compositeOver(scheme.background)
        assertContrast(scheme.onSurface, disabledButtonContainer, "button progress on the disabled button container")
        assertContrast(scheme.onSurface, scheme.surfaceVariant, "server summary primary text")
        assertContrast(scheme.onSurfaceVariant, scheme.surfaceVariant, "server summary secondary text")
        assertContrast(scheme.error, scheme.surfaceVariant, "server warnings on the summary card")
    }

    private fun assertContrast(foreground: Color, background: Color, label: String) {
        val ratio = contrastRatio(foreground, background)
        assertTrue(
            String.format(Locale.US, "%s contrast is %.2f:1, below WCAG AA 4.5:1", label, ratio),
            ratio >= 4.5f,
        )
    }

    private fun contrastRatio(first: Color, second: Color): Float {
        val lighter = maxOf(first.luminance(), second.luminance())
        val darker = minOf(first.luminance(), second.luminance())
        return (lighter + 0.05f) / (darker + 0.05f)
    }
}
