package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Test
import ph.jiln.attendance.ui.GlossaryDialogSizing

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
}
