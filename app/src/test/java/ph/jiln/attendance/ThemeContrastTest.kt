package ph.jiln.attendance

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AccentTheme
import ph.jiln.attendance.ui.jilnColorScheme
import ph.jiln.attendance.ui.jilnExtraColors

/**
 * Guards the theme foundation: every accent in both modes keeps readable
 * contrast, gold is never paired with white text, and Material 3 container
 * roles stay app colors instead of the purple-neutral baseline palette.
 */
class ThemeContrastTest {

    private fun contrast(foreground: Color, background: Color): Float {
        val a = foreground.luminance()
        val b = background.luminance()
        val hi = maxOf(a, b)
        val lo = minOf(a, b)
        return (hi + 0.05f) / (lo + 0.05f)
    }

    private fun assertContrast(what: String, fg: Color, bg: Color, minimum: Float = 4.5f) {
        val ratio = contrast(fg, bg)
        assertTrue("$what contrast ${"%.2f".format(ratio)} < $minimum".replace(',', '.'), ratio >= minimum)
    }

    @Test
    fun `every accent passes text contrast in light and dark`() {
        for (accent in AccentTheme.entries) {
            for (dark in listOf(false, true)) {
                val s = jilnColorScheme(dark, accent)
                val x = jilnExtraColors(dark, s)
                val label = "${accent.name}/${if (dark) "dark" else "light"}"
                assertContrast("$label onPrimary/primary", s.onPrimary, s.primary)
                assertContrast("$label onSecondary/secondary (gold)", s.onSecondary, s.secondary)
                assertContrast("$label primary/surface", s.primary, s.surface)
                assertContrast("$label onSurface/surface", s.onSurface, s.surface)
                assertContrast("$label onSurfaceVariant/surface", s.onSurfaceVariant, s.surface)
                assertContrast("$label onBackground/background", s.onBackground, s.background)
                assertContrast("$label onSurfaceVariant/background", s.onSurfaceVariant, s.background)
                assertContrast("$label onPrimaryContainer/primaryContainer", s.onPrimaryContainer, s.primaryContainer)
                assertContrast("$label onSecondaryContainer/secondaryContainer", s.onSecondaryContainer, s.secondaryContainer)
                assertContrast("$label onErrorContainer/errorContainer", s.onErrorContainer, s.errorContainer)
                assertContrast("$label inverseOnSurface/inverseSurface", s.inverseOnSurface, s.inverseSurface)
                assertContrast("$label onHero/heroTop", x.onHero, x.heroTop)
                assertContrast("$label onHero/heroBottom", x.onHero, x.heroBottom)
                assertContrast("$label goldInk/surface", x.goldInk, s.surface)
                assertContrast("$label goldInk/background", x.goldInk, s.background)
                // Progress bar on the hero is a non-text graphic (WCAG 1.4.11: 3:1).
                assertContrast("$label heroAccent/heroBottom", x.heroAccent, x.heroBottom, minimum = 3f)
                assertContrast("$label success/surface", x.success, s.surface)
                assertContrast("$label warning/surface", x.warning, s.surface)
                assertContrast("$label onSuccessContainer/successContainer", x.onSuccessContainer, x.successContainer)
                assertContrast("$label onWarningContainer/warningContainer", x.onWarningContainer, x.warningContainer)
            }
        }
    }

    @Test
    fun `gold is never paired with white text`() {
        for (accent in AccentTheme.entries) {
            val light = jilnColorScheme(false, accent)
            // White on gold is ~2.4:1; onSecondary must be dark ink instead.
            assertTrue(contrast(Color.White, light.secondary) < 3f)
            assertTrue("onSecondary should not be white", light.onSecondary != Color.White)
        }
    }

    @Test
    fun `material container roles are app colors not the M3 purple baseline`() {
        for (accent in AccentTheme.entries) {
            val light = jilnColorScheme(false, accent)
            assertTrue(light.surfaceContainerHigh != Color(0xFFECE6F0))
            assertTrue(light.surfaceContainer != Color(0xFFF3EDF7))
            assertTrue(light.inverseSurface != Color(0xFF313033))
            assertTrue(light.outlineVariant != Color(0xFFCAC4D0))
            assertTrue(light.errorContainer != Color(0xFFF9DEDC))
            val dark = jilnColorScheme(true, accent)
            assertTrue(dark.surfaceContainerHigh != Color(0xFF49454F))
            assertTrue(dark.inverseSurface != Color(0xFFE6E1E5))
            assertTrue(dark.outlineVariant != Color(0xFF49454F))
        }
    }
}
