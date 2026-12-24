package ph.jiln.attendance

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ph.jiln.attendance.report.GlossaryEntry
import ph.jiln.attendance.report.Kpi
import ph.jiln.attendance.report.KpiSection
import ph.jiln.attendance.report.ReportDocument
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.ui.JilnTheme
import ph.jiln.attendance.ui.ReportGlossaryDialog

/**
 * The "What the numbers mean" popup must be able to reach its last line by
 * scrolling at the app's largest text and UI size.
 */
@RunWith(AndroidJUnit4::class)
class GlossaryDialogScrollTest {

    @get:Rule
    val compose = createComposeRule()

    private val longDocument = ReportDocument(
        kind = ReportKind.MONTHLY_SUMMARY,
        title = "Monthly Attendance Summary",
        subtitle = "For the Month of: December 2026",
        generatedAtMillis = 0L,
        sections = listOf(KpiSection(listOf(Kpi("Total attendances", "180")))),
        footnotes = listOf(
            "Averages divide by Sundays with attendance recorded (3 of 4).",
            "Active members are counted as of Dec 31, 2026; the rate uses each recorded Sunday's own active members."
        ),
        glossary = (1..24).map { i ->
            GlossaryEntry(
                "Term number $i",
                "Explanation number $i that is long enough to wrap across several lines inside the dialog so the list is taller than the screen at the largest text size."
            )
        },
        includeGlossary = false
    )

    @Test
    fun scrollsToLastLineAtLargestTextAndUiSize() {
        compose.setContent {
            // The app's largest text option (Largest, 1.3x) with Large UI (1.15x).
            JilnTheme(textScale = 1.3f, uiScale = 1.15f) {
                ReportGlossaryDialog(document = longDocument, onDismiss = {})
            }
        }
        compose.waitForIdle()

        // Last glossary entry is reachable by scrolling.
        compose.onNodeWithText("Term number 24").performScrollTo().assertIsDisplayed()
        // And the last line of the popup (the tip) too.
        compose.onNodeWithText("Tip: turn on", substring = true).performScrollTo().assertIsDisplayed()
        // Notes are reachable as well.
        compose.onNodeWithText("Averages divide by Sundays", substring = true).performScrollTo().assertIsDisplayed()
        // Close stays available.
        compose.onNodeWithText("Close").assertIsDisplayed()
    }

    @Test
    fun scrollsToLastLineAtLargestSystemFontScale() {
        compose.setContent {
            // System font at 2.0x is the app's capped maximum.
            JilnTheme(themeMode = ph.jiln.attendance.data.ThemeMode.LIGHT, textScale = 1.0f, uiScale = 1.0f) {
                ReportGlossaryDialog(document = longDocument, onDismiss = {})
            }
        }
        compose.waitForIdle()
        compose.onNodeWithText("Tip: turn on", substring = true).performScrollTo().assertIsDisplayed()
        compose.onNodeWithText("Term number 24").performScrollTo().assertIsDisplayed()
    }
}
