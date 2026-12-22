package ph.jiln.attendance

import androidx.compose.ui.graphics.Color
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.ui.GlossaryDialogSizing
import ph.jiln.attendance.ui.JilnColors
import ph.jiln.attendance.ui.heroChipStyle
import kotlin.math.pow

class HomeAndGlossaryUiTest {

    // -- Glossary dialog sizing -------------------------------------------

    @Test
    fun dialogWidthIsNearlyFullWidthWithMargins() {
        assertEquals(328f, GlossaryDialogSizing.widthDp(360f), 0.001f)
        assertEquals(379f, GlossaryDialogSizing.widthDp(411f), 0.001f)
    }

    @Test
    fun dialogWidthIsCappedOnLargeScreens() {
        assertEquals(GlossaryDialogSizing.MAX_WIDTH_DP, GlossaryDialogSizing.widthDp(800f), 0.001f)
        assertEquals(GlossaryDialogSizing.MAX_WIDTH_DP, GlossaryDialogSizing.widthDp(1200f), 0.001f)
    }

    @Test
    fun dialogWidthNeverNegativeOnTinyScreens() {
        assertEquals(0f, GlossaryDialogSizing.widthDp(32f), 0.001f)
        assertEquals(0f, GlossaryDialogSizing.widthDp(0f), 0.001f)
    }

    @Test
    fun dialogHeightIsCappedAtSeventyPercent() {
        assertEquals(700f, GlossaryDialogSizing.maxHeightDp(1000f), 0.001f)
        assertEquals(560f, GlossaryDialogSizing.maxHeightDp(800f), 0.001f)
        assertEquals(0f, GlossaryDialogSizing.maxHeightDp(0f), 0.001f)
        assertEquals(0f, GlossaryDialogSizing.maxHeightDp(-100f), 0.001f)
    }

    // -- Home hero chip (on navy) -----------------------------------------

    @Test
    fun selectedHeroChipIsGoldWithReadableNavyText() {
        val style = heroChipStyle(selected = true)
        assertEquals(JilnColors.Gold, style.container)
        assertEquals(JilnColors.Navy, style.content)
        assertTrue(
            "navy-on-gold contrast ${contrast(style.content, style.container)} < 4.5",
            contrast(style.content, style.container) >= 4.5
        )
        // The selected pill itself must stand out from the navy card behind it.
        assertTrue(
            "gold-on-navy contrast ${contrast(style.container, JilnColors.Navy)} < 3.0",
            contrast(style.container, JilnColors.Navy) >= 3.0
        )
    }

    @Test
    fun unselectedHeroChipRecedesButStaysReadable() {
        val style = heroChipStyle(selected = false)
        // Faint ghost fill behind the light text.
        assertTrue("unselected container alpha ${style.container.alpha} >= 0.2", style.container.alpha < 0.2f)
        assertTrue(
            "header-blue-on-navy contrast ${contrast(style.content, JilnColors.Navy)} < 4.5",
            contrast(style.content, JilnColors.Navy) >= 4.5
        )
    }

    @Test
    fun selectedAndUnselectedHeroChipsAreVisiblyDistinct() {
        val selected = heroChipStyle(selected = true)
        val unselected = heroChipStyle(selected = false)
        assertTrue(selected.container != unselected.container)
        assertTrue(selected.content != unselected.content)
        assertTrue(selected.border != unselected.border)
    }

    // -- WCAG contrast helpers ---------------------------------------------

    private fun luminance(c: Color): Double {
        fun lin(v: Float): Double =
            if (v <= 0.03928f) v / 12.92 else ((v + 0.055) / 1.055).pow(2.4)
        return 0.2126 * lin(c.red) + 0.7152 * lin(c.green) + 0.0722 * lin(c.blue)
    }

    private fun contrast(a: Color, b: Color): Double {
        val la = luminance(a)
        val lb = luminance(b)
        return (maxOf(la, lb) + 0.05) / (minOf(la, lb) + 0.05)
    }
}
