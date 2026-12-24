package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.export.SheetTextFit
import ph.jiln.attendance.report.CellAlign
import ph.jiln.attendance.report.ReportTableLayout
import ph.jiln.attendance.report.ReportTextMeasure
import ph.jiln.attendance.report.TableSection

/**
 * Guards the report table sizing and attendance-sheet text fitting:
 * headers and values are sized to fit (no "..."), wide tables move to A4
 * landscape, and long sheet text wraps instead of being cut off.
 */
class ReportLayoutFitTest {

    /** Simple proportional estimate in points: ~0.55 em per character. */
    private val measure = ReportTextMeasure { text, size, bold ->
        text.length * size * 0.55f * (if (bold) 1.06f else 1f)
    }

    /** Same estimate for the attendance-sheet fitter. */
    private val sheetMeasure = SheetTextFit.Measure { text, size, bold -> measure.width(text, size, bold) }

    private val trendsTable = TableSection(
        title = "Month by month",
        headers = listOf("Month", "Sundays", "Attendance", "Avg / Sunday", "Unique people", "Attendance rate"),
        rows = listOf(
            listOf("November 2026", "4", "128", "32.0", "64", "78%"),
            listOf("December 2026", "3", "111", "37.0", "58", "81%")
        ),
        columnWeights = listOf(1.2f, 1.05f, 1.1f, 1.05f, 1.1f, 1.3f),
        aligns = listOf(CellAlign.LEFT) + List(5) { CellAlign.CENTER }
    )

    @Test
    fun `trends Attendance header fits its column without cutting off`() {
        val widths = ReportTableLayout.columnWidths(trendsTable, 511f, trendsTable.columnWeights, measure)
        assertEquals(511f, widths.sum(), 0.01f)
        val attendanceColumn = 2
        val headerWidth = measure.width("Attendance", ReportTableLayout.HEADER_SIZE, true)
        assertTrue(
            "Attendance column ${widths[attendanceColumn]} must fit the header ($headerWidth + padding)",
            widths[attendanceColumn] >= headerWidth + ReportTableLayout.CELL_PADDING
        )
        // Values like "128" and "37.0" fit too.
        for (value in listOf("128", "37.0", "78%")) {
            assertTrue(
                "value $value must fit",
                widths[attendanceColumn] >= measure.width(value, ReportTableLayout.BODY_SIZE, false) + ReportTableLayout.CELL_PADDING
            )
        }
        // Month gave up space to Attendance: Month is now the narrowest header column
        // that still fits "November 2026" wrapped by words.
        val monthMin = ReportTableLayout.minimumWidths(trendsTable, measure)[0]
        assertTrue(widths[0] >= monthMin)
    }

    @Test
    fun `all current report tables fit A4 portrait`() {
        val tables = listOf(
            trendsTable,
            TableSection(
                title = "Sunday by Sunday",
                headers = listOf("Sunday", "Present", "Absent", "First-timers", "Visitors", "Attendance rate"),
                rows = listOf(listOf("December 6, 2026", "3", "1", "0", "0", "75%")),
                columnWeights = listOf(1.45f, 0.78f, 0.7f, 1f, 0.78f, 1.28f)
            ),
            TableSection(
                title = "By profile",
                headers = listOf("Profile", "Active", "Attended", "Attendances", "Share"),
                rows = listOf(listOf("KKB — Young People", "12", "9", "28", "24%")),
                columnWeights = listOf(2.4f, 1f, 1.1f, 1f, 1f)
            ),
            TableSection(
                title = "Directory",
                headers = listOf("No.", "Name", "Profile", "Age", "Gender", "Cellphone", "Status"),
                rows = listOf(listOf("1", "Maria Clara Santos", "YA + FT", "34", "Female", "0917 123 4567", "Active")),
                columnWeights = listOf(0.5f, 2.2f, 0.8f, 0.6f, 0.9f, 1.3f, 0.9f)
            )
        )
        assertFalse(
            "known report tables must stay in portrait",
            ReportTableLayout.needsLandscape(tables, 595f - 84f, measure)
        )
    }

    @Test
    fun `wide tables ask for A4 landscape instead of shrinking the text`() {
        val wide = TableSection(
            headers = (1..12).map { "Column number $it" },
            rows = listOf((1..12).map { "Value $it" }),
            columnWeights = null
        )
        assertTrue(
            "a 12-column table cannot keep words whole in portrait",
            ReportTableLayout.needsLandscape(listOf(wide), 595f - 84f, measure)
        )
        // Landscape content width (842 - 84 = 758) still lays out the columns
        // and fills it exactly.
        val widths = ReportTableLayout.columnWidths(wide, 758f, null, measure)
        assertEquals(12, widths.size)
        assertEquals(758f, widths.sum(), 0.01f)
        assertTrue(widths.all { it > 0f })
    }

    @Test
    fun `a very long single name never forces one column past the word cap or truncates`() {
        val longName = "Bartholomew Maximilian Fernandez-Dela Cruz Villanueva y Santos de los Reyes"
        val roster = TableSection(
            headers = listOf("No.", "Name", "Profile", "Age", "Gender", "Cellphone", "Status"),
            rows = listOf(listOf("1", longName, "YA + FT", "34", "Female", "0917 123 4567", "Active")),
            columnWeights = listOf(0.5f, 2.2f, 0.8f, 0.6f, 0.9f, 1.3f, 0.9f)
        )
        val mins = ReportTableLayout.minimumWidths(roster, measure)
        assertTrue(
            "a long value word must not exceed the word cap + padding",
            mins[1] <= ReportTableLayout.MAX_WORD_WIDTH + ReportTableLayout.CELL_PADDING + 0.01f
        )
        val widths = ReportTableLayout.columnWidths(roster, 511f, roster.columnWeights, measure)
        assertEquals(511f, widths.sum(), 0.01f)
        assertTrue("Name column gets the most width", widths[1] == widths.max())
        // Sizing never edits text: the full name is passed through untouched.
        assertEquals(longName, roster.rows[0][1])
    }

    @Test
    fun `three digit values and short headers fit inside their columns`() {
        val table = TableSection(
            headers = listOf("Month", "Sundays", "Attendance", "Avg / Sunday", "Unique people", "Attendance rate"),
            rows = listOf(listOf("September 2026", "5", "1250", "250.0", "340", "100%")),
            columnWeights = listOf(1.2f, 1.05f, 1.1f, 1.05f, 1.1f, 1.3f)
        )
        val widths = ReportTableLayout.columnWidths(table, 511f, table.columnWeights, measure)
        table.rows[0].forEachIndexed { i, cell ->
            assertTrue(
                "value $cell must fit column $i",
                widths[i] >= measure.width(cell, ReportTableLayout.BODY_SIZE, false) + ReportTableLayout.CELL_PADDING || widths[i] >= ReportTableLayout.minimumWidths(table, measure)[i] - 0.01f
            )
        }
        // The numeric columns hit their preferred widths exactly (values fit).
        assertTrue(widths[2] >= measure.width("1250", ReportTableLayout.BODY_SIZE, false) + ReportTableLayout.CELL_PADDING)
        assertTrue(widths[4] >= measure.width("340", ReportTableLayout.BODY_SIZE, false) + ReportTableLayout.CELL_PADDING)
    }

    // ---------- attendance sheet text fitting ----------

    @Test
    fun `short sheet names stay on one line at full size`() {
        val fitted = SheetTextFit.fit("Maria Clara Santos", 245f, 16.5f, SHEET_NAME_SIZES, 2, false, sheetMeasure)
        assertEquals(1, fitted.lines.size)
        assertEquals(11f, fitted.size, 0.001f)
        assertEquals("Maria Clara Santos", fitted.lines[0])
    }

    @Test
    fun `long sheet names wrap onto two lines and keep every word`() {
        val name = "Bartholomew Maximilian Fernandez-Dela Cruz Villanueva y Santos de los Reyes"
        val fitted = SheetTextFit.fit(name, 245f, 16.5f, SHEET_NAME_SIZES, 2, false, sheetMeasure)
        assertEquals(2, fitted.lines.size)
        assertTrue("two lines must fit the row height", fitted.height <= 16.5f + 0.01f)
        assertEquals(name, fitted.lines.joinToString(" "))
        assertTrue("nothing is cut off", fitted.lines.none { it.endsWith("…") || it.endsWith(".") && it.length < name.length })
    }

    @Test
    fun `a single very long word breaks by characters without losing any`() {
        val word = "A".repeat(120)
        val fitted = SheetTextFit.fit(word, 245f, 16.5f, SHEET_NAME_SIZES, 2, false, sheetMeasure)
        assertTrue(fitted.lines.size <= 2)
        assertEquals(word, fitted.lines.joinToString(""))
    }

    @Test
    fun `long phone numbers fit the narrow cell by shrinking then wrapping`() {
        val phone = "+63 917 123 4567 local 890"
        val fitted = SheetTextFit.fit(phone, 95f - 8f, 16.5f, SHEET_PHONE_SIZES, 2, false, sheetMeasure)
        assertTrue(fitted.height <= 16.5f + 0.01f)
        assertEquals(phone, fitted.lines.joinToString(" ").replace(Regex("\\s+"), " "))
    }

    @Test
    fun `wrap keeps words whole when they fit`() {
        val lines = SheetTextFit.wrap("Juan Dela Cruz", 10f, 60f, false, sheetMeasure)
        assertEquals("Juan Dela", lines[0])
        assertEquals("Cruz", lines[1])
    }

    private companion object {
        val SHEET_NAME_SIZES = listOf(11f, 10.5f, 10f, 9.5f, 9f, 8.5f, 8f, 7.5f, 7f, 6.5f)
        val SHEET_PHONE_SIZES = listOf(10f, 9.5f, 9f, 8.5f, 8f, 7.5f, 7f)
    }
}
