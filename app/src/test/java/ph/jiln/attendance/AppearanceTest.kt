package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AccentTheme
import ph.jiln.attendance.data.AppearanceMath
import ph.jiln.attendance.data.TabLabelMode
import ph.jiln.attendance.data.TextSizeOption
import ph.jiln.attendance.data.ThemeMode
import ph.jiln.attendance.data.UiSizeOption

class AppearanceTest {

    @Test
    fun `enum parsing falls back to defaults`() {
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromName(null))
        assertEquals(ThemeMode.SYSTEM, ThemeMode.fromName("bogus"))
        assertEquals(ThemeMode.DARK, ThemeMode.fromName("DARK"))
        assertEquals(AccentTheme.NAVY_GOLD, AccentTheme.fromName("nope"))
        assertEquals(AccentTheme.FOREST, AccentTheme.fromName("FOREST"))
        assertEquals(TabLabelMode.AUTO, TabLabelMode.fromName(null))
        assertEquals(TextSizeOption.SYSTEM, TextSizeOption.fromName("bogus"))
        assertEquals(UiSizeOption.STANDARD, UiSizeOption.fromName(null))
    }

    @Test
    fun `effective font scale applies option and caps at 2x`() {
        assertEquals(1.0f, AppearanceMath.effectiveFontScale(1.0f, 1.0f), 0.001f)
        assertEquals(1.3f, AppearanceMath.effectiveFontScale(1.0f, 1.3f), 0.001f)
        // 2.0x system font with Largest option would be 2.6x — capped.
        assertEquals(2.0f, AppearanceMath.effectiveFontScale(2.0f, 1.3f), 0.001f)
        assertEquals(1.15f, AppearanceMath.effectiveFontScale(1.0f, 1.15f), 0.001f)
    }

    @Test
    fun `density font scale keeps rendered text size at the chosen option`() {
        // UI Large (1.15x density) must not change rendered text size:
        // densityFontScale = effective / uiScale.
        val rendered = AppearanceMath.densityFontScale(1.0f, 1.0f, 1.15f) * 1.15f
        assertEquals(1.0f, rendered, 0.001f)
        val renderedLargeText = AppearanceMath.densityFontScale(1.0f, 1.3f, 0.9f) * 0.9f
        assertEquals(1.3f, renderedLargeText, 0.001f)
    }

    @Test
    fun `ui scale is clamped`() {
        assertEquals(1.15f, AppearanceMath.uiScale(1.5f), 0.001f)
        assertEquals(0.85f, AppearanceMath.uiScale(0.5f), 0.001f)
        assertEquals(1.0f, AppearanceMath.uiScale(1.0f), 0.001f)
    }

    @Test
    fun `label fitting shrinks long labels but never below the floor`() {
        // Fits: unchanged.
        assertEquals(
            12f,
            AppearanceMath.fittedLabelSp(12f, textWidthAtBasePx = 60f, availableWidthPx = 80f),
            0.001f
        )
        // "Attendance" at 2.0x font in a ~80dp tab: measured 180px, room 90px -> half size.
        val shrunk = AppearanceMath.fittedLabelSp(
            baseSp = 24f, textWidthAtBasePx = 180f, availableWidthPx = 90f
        )
        assertEquals(12f, shrunk, 0.001f)
        // Extreme squeeze stops at the 9sp floor.
        val floored = AppearanceMath.fittedLabelSp(
            baseSp = 24f, textWidthAtBasePx = 400f, availableWidthPx = 80f
        )
        assertEquals(AppearanceMath.MIN_LABEL_SP, floored, 0.001f)
        assertTrue(floored >= 9f)
        // Degenerate inputs fall back to base size.
        assertEquals(12f, AppearanceMath.fittedLabelSp(12f, 0f, 80f), 0.001f)
        assertEquals(12f, AppearanceMath.fittedLabelSp(12f, 100f, 0f), 0.001f)
    }
}
