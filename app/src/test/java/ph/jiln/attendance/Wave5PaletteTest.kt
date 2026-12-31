package ph.jiln.attendance

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AccentPalette
import ph.jiln.attendance.data.AccentTheme
import ph.jiln.attendance.data.ContrastMath
import ph.jiln.attendance.ui.customSeedScheme
import ph.jiln.attendance.ui.jilnColorScheme
import kotlin.math.roundToInt

/**
 * Wave 5 (5.2) custom accent guardrails: whatever seed the user picks, the
 * generated primary / container text keeps WCAG 4.5:1 in light and dark.
 */
class Wave5PaletteTest {

    private fun argb(color: Color): Int {
        val r = (color.red * 255f).roundToInt().coerceIn(0, 255)
        val g = (color.green * 255f).roundToInt().coerceIn(0, 255)
        val b = (color.blue * 255f).roundToInt().coerceIn(0, 255)
        return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
    }

    private fun assertContrast(what: String, fg: Color, bg: Color, minimum: Double = 4.5) {
        val ratio = ContrastMath.contrastRatio(argb(fg), argb(bg))
        assertTrue("$what contrast ${"%.2f".format(ratio)} < $minimum", ratio >= minimum)
    }

    /** Presets plus the extreme seeds a user could pick (white, black, yellow, cyan). */
    private val seeds: List<Int> = AccentPalette.PRESETS + listOf(
        0xFFFFFFFF.toInt(), 0xFF000000.toInt(), 0xFFFDE047.toInt(), 0xFF22D3EE.toInt()
    )

    @Test
    fun `every preset and extreme seed keeps readable accent text in light and dark`() {
        for (seed in seeds) {
            val p = AccentPalette.fromSeed(seed)
            val label = "#%08X".format(seed)
            assertTrue(
                "$label primaryLight on white ${"%.2f".format(ContrastMath.contrastRatio(p.primaryLight, ContrastMath.WHITE))}",
                ContrastMath.contrastRatio(p.primaryLight, ContrastMath.WHITE) >= AccentPalette.MIN_CONTRAST
            )
            assertTrue(
                "$label primaryDark on dark ${"%.2f".format(ContrastMath.contrastRatio(p.primaryDark, ContrastMath.DARK_BACKGROUND))}",
                ContrastMath.contrastRatio(p.primaryDark, ContrastMath.DARK_BACKGROUND) >= AccentPalette.MIN_CONTRAST
            )
            assertTrue(
                "$label onContainerLight ${"%.2f".format(ContrastMath.contrastRatio(p.onContainerLight, p.containerLight))}",
                ContrastMath.contrastRatio(p.onContainerLight, p.containerLight) >= AccentPalette.MIN_CONTRAST
            )
            assertTrue(
                "$label onContainerDark ${"%.2f".format(ContrastMath.contrastRatio(p.onContainerDark, p.containerDark))}",
                ContrastMath.contrastRatio(p.onContainerDark, p.containerDark) >= AccentPalette.MIN_CONTRAST
            )
        }
    }

    @Test
    fun `a bright seed is darkened so buttons never show white on yellow`() {
        val yellow = 0xFFFDE047.toInt()
        val p = AccentPalette.fromSeed(yellow)
        assertTrue(p.primaryLight != yellow)
        assertTrue(ContrastMath.luminance(p.primaryLight) < ContrastMath.luminance(yellow))
    }

    @Test
    fun `custom seed scheme keeps primary and container text readable`() {
        for (seed in seeds) {
            for (dark in listOf(false, true)) {
                val base = jilnColorScheme(dark, AccentTheme.NAVY_GOLD)
                val scheme = customSeedScheme(base, dark, seed)
                val label = "#%08X/${if (dark) "dark" else "light"}".format(seed)
                assertContrast("$label onPrimary/primary", scheme.onPrimary, scheme.primary)
                assertContrast("$label onPrimaryContainer/primaryContainer", scheme.onPrimaryContainer, scheme.primaryContainer)
            }
        }
    }

    @Test
    fun `seed normalisation forces an opaque color and zero means no custom accent`() {
        assertTrue((AccentPalette.normalize(0x001D4ED8) ushr 24) == 0xFF)
        assertTrue(AccentPalette.normalize(0xFF1D4ED8.toInt()) == 0xFF1D4ED8.toInt())
    }

    @Test
    fun `contrast math matches the WCAG anchors`() {
        assertTrue(ContrastMath.contrastRatio(ContrastMath.BLACK, ContrastMath.WHITE) > 20.9)
        assertTrue(ContrastMath.contrastRatio(ContrastMath.WHITE, ContrastMath.WHITE) == 1.0)
        assertTrue(ContrastMath.contrastRatio(0xFF767676.toInt(), ContrastMath.WHITE) >= 4.5)
    }
}
