package ph.jiln.attendance

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Regression guard for 5.2.5 / 5.2.6: the picture share card lives on Pulse
 * only. No report preview or export screen may open the card dialog, draw a
 * card icon, or build a report card.
 */
class ReportShareCardRemovedTest {

    /** Gradle runs unit tests from the module folder; allow the repo root too. */
    private fun mainDir(): File {
        for (candidate in listOf("src/main/java/ph/jiln/attendance", "app/src/main/java/ph/jiln/attendance")) {
            val dir = File(candidate)
            if (dir.isDirectory) return dir
        }
        throw AssertionError("main sources not found from ${File(".").absolutePath}")
    }

    private fun sources(dir: File): List<File> =
        dir.walkTopDown().filter { it.isFile && it.name.endsWith(".kt") }.toList()

    private fun reportPreviewBody(): String {
        val lines = File(mainDir(), "ui/ReportsScreens.kt").readLines()
        val startLine = lines.indexOfFirst { it.startsWith("fun ReportPreviewScreen(") }
        assertTrue("ReportPreviewScreen not found", startLine >= 0)
        val body = StringBuilder()
        var depth = 0
        var seenBrace = false
        for (index in startLine until lines.size) {
            val line = lines[index]
            if (index > startLine && (
                    line.startsWith("@Composable") || line.startsWith("private ") ||
                        line.startsWith("internal ") || line.startsWith("fun ")
                    )
            ) break
            body.appendLine(line)
            depth += line.count { it == '{' } - line.count { it == '}' }
            if (line.contains("{")) seenBrace = true
            if (seenBrace && depth <= 0) break
        }
        return body.toString()
    }

    @Test
    fun `share card dialog is opened only from Pulse`() {
        val uiDir = File(mainDir(), "ui")
        // Call sites only: ShareCardUi.kt declares the dialog, Pulse calls it.
        val callers = sources(uiDir)
            .filter { file -> file.readLines().any { it.trim().startsWith("ShareCardPreviewDialog(") } }
            .map { it.name }
        assertEquals(listOf("InsightsScreen.kt"), callers)
    }

    @Test
    fun `report preview carries no share card button or dialog`() {
        val body = reportPreviewBody()
        // Positive control: the report preview is really the one we think it is.
        assertTrue("ReportPreviewScreen should still offer Print", body.contains("Print report"))
        assertTrue("ReportPreviewScreen should still offer Share", body.contains("Share report"))
        for (banned in listOf(
            "ShareCardPreviewDialog",
            "ShareCardBuilder",
            "Icons.Filled.Image",
            "shareCardAllowNames",
            "Share summary card",
            "Share report card"
        )) {
            assertFalse("ReportPreviewScreen must not use $banned", body.contains(banned))
        }
    }

    @Test
    fun `report card builders and writers no longer exist`() {
        val all = sources(mainDir()).joinToString("\n") { it.readText() }
        for (banned in listOf(
            "fun forReport(",
            "writeReportShareCard",
            "prepareReportCardShare",
            "JILN_Report_Card_",
            "PEOPLE_LISTING"
        )) {
            assertFalse("report share card code must be gone: $banned", all.contains(banned))
        }
        // The Pulse card stays.
        assertTrue("Pulse card builder must stay", all.contains("fun forInsights("))
        assertTrue("Pulse card writer must stay", all.contains("writeInsightsShareCard"))
    }
}
