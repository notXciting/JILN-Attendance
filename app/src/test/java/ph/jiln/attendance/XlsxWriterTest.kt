package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.report.ChartSection
import ph.jiln.attendance.report.Kpi
import ph.jiln.attendance.report.KpiSection
import ph.jiln.attendance.report.ParagraphSection
import ph.jiln.attendance.report.ReportDocument
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportXlsx
import ph.jiln.attendance.report.TableSection
import ph.jiln.attendance.report.XlsxWriter
import java.io.ByteArrayInputStream
import java.util.zip.ZipInputStream

class XlsxWriterTest {

    private fun entries(bytes: ByteArray): Map<String, String> {
        val out = linkedMapOf<String, String>()
        ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
            while (true) {
                val entry = zip.nextEntry ?: break
                out[entry.name] = zip.readBytes().toString(Charsets.UTF_8)
                zip.closeEntry()
            }
        }
        return out
    }

    @Test
    fun workbookHasThePartsExcelNeeds() {
        val bytes = XlsxWriter.write(
            listOf(XlsxWriter.Sheet("Summary", listOf(listOf(XlsxWriter.Cell.Text("Hello")))))
        )
        val parts = entries(bytes)
        assertEquals(
            listOf(
                "[Content_Types].xml",
                "_rels/.rels",
                "xl/workbook.xml",
                "xl/_rels/workbook.xml.rels",
                "xl/styles.xml",
                "xl/worksheets/sheet1.xml"
            ),
            parts.keys.toList()
        )
        assertTrue(parts["[Content_Types].xml"]!!.contains("spreadsheetml.sheet.main+xml"))
        assertTrue(parts["xl/workbook.xml"]!!.contains("<sheet name=\"Summary\" sheetId=\"1\" r:id=\"rId1\"/>"))
        assertTrue(parts["xl/_rels/workbook.xml.rels"]!!.contains("rId2"))
        assertTrue(parts["xl/worksheets/sheet1.xml"]!!.contains("inlineStr"))
    }

    @Test
    fun textIsEscapedAndLineBreaksBecomeSpaces() {
        val sheet = XlsxWriter.Sheet(
            "A & B",
            listOf(listOf(XlsxWriter.Cell.Text("Tom & Jerry <3 \"quoted\"\nline two")))
        )
        val parts = entries(XlsxWriter.write(listOf(sheet)))
        val xml = parts["xl/worksheets/sheet1.xml"]!!
        assertTrue(xml.contains("Tom &amp; Jerry &lt;3 &quot;quoted&quot; line two"))
        assertTrue(parts["xl/workbook.xml"]!!.contains("name=\"A &amp; B\""))
    }

    @Test
    fun numbersAreNumbersAndPhoneOrZeroPaddedTextStaysText() {
        assertTrue(XlsxWriter.numericOrText("12") is XlsxWriter.Cell.Number)
        assertTrue(XlsxWriter.numericOrText("12.5") is XlsxWriter.Cell.Number)
        assertTrue(XlsxWriter.numericOrText("1,234") is XlsxWriter.Cell.Number)
        assertTrue(XlsxWriter.numericOrText("09171234567") is XlsxWriter.Cell.Text)
        assertTrue(XlsxWriter.numericOrText("+639171234567") is XlsxWriter.Cell.Text)
        assertTrue(XlsxWriter.numericOrText("85%") is XlsxWriter.Cell.Text)
        assertTrue(XlsxWriter.numericOrText("") is XlsxWriter.Cell.Empty)
        assertTrue(XlsxWriter.numericOrText("Jan 2026") is XlsxWriter.Cell.Text)
    }

    @Test
    fun sheetNamesAreSanitisedTrimmedAndUnique() {
        val names = XlsxWriter.uniqueSheetNames(
            listOf("Week 1: Jan/Feb", "week 1: jan/feb", "A very long sheet name that exceeds thirty one characters")
        )
        assertEquals("Week 1  Jan Feb", names[0])
        assertEquals("week 1  jan feb (2)", names[1])
        assertTrue(names[2].length <= 31)
        assertEquals(3, names.distinct().size)
    }

    @Test
    fun boldRowsGetTheBoldStyleAndEmptyCellsAreSkipped() {
        val sheet = XlsxWriter.Sheet(
            name = "T",
            rows = listOf(
                listOf(XlsxWriter.Cell.Text("Name"), XlsxWriter.Cell.Text("Count")),
                listOf(XlsxWriter.Cell.Text("Ana"), XlsxWriter.Cell.Number(3.0)),
                listOf(XlsxWriter.Cell.Text("Ben"), XlsxWriter.Cell.Empty)
            ),
            boldRows = setOf(0)
        )
        val xml = entries(XlsxWriter.write(listOf(sheet)))["xl/worksheets/sheet1.xml"]!!
        assertTrue(xml.contains("<c r=\"A1\" t=\"inlineStr\" s=\"1\">"))
        assertTrue(xml.contains("<c r=\"B2\"><v>3</v></c>"))
        assertFalse(xml.contains("r=\"B3\""))
    }

    @Test
    fun reportDocumentBecomesSummaryPlusOneSheetPerTable() {
        val document = ReportDocument(
            kind = ReportKind.MONTHLY_SUMMARY,
            title = "Monthly Attendance Summary",
            subtitle = "January 2026 - Main Church",
            generatedAtMillis = 0L,
            sections = listOf(
                KpiSection(listOf(Kpi("Average attendance", "84"), Kpi("Rate", "78%"))),
                ParagraphSection("Steady growth this month."),
                ChartSection("Attendance by Sunday", listOf("Jan 4", "Jan 11"), listOf(80.0, 88.0)),
                TableSection(
                    title = "Sunday by Sunday",
                    headers = listOf("Date", "Total"),
                    rows = listOf(listOf("Jan 4", "80"), listOf("Jan 11", "88"))
                ),
                TableSection(
                    title = "By profile",
                    headers = listOf("Profile", "Count"),
                    rows = listOf(listOf("Members", "70"))
                )
            ),
            footnotes = listOf("Generated by JILN Attendance")
        )
        val bytes = ReportXlsx.write(document)
        val parts = entries(bytes)
        assertEquals(3, parts.keys.count { it.startsWith("xl/worksheets/sheet") })
        val summary = parts["xl/worksheets/sheet1.xml"]!!
        assertTrue(summary.contains("Monthly Attendance Summary"))
        assertTrue(summary.contains("Steady growth this month."))
        assertTrue(summary.contains("<c r=\"B5\"><v>84</v></c>") || summary.contains("<v>84</v>"))
        assertTrue(summary.contains("Attendance by Sunday"))
        assertTrue(summary.contains("Generated by JILN Attendance"))
        val workbook = parts["xl/workbook.xml"]!!
        assertTrue(workbook.contains("name=\"Summary\""))
        assertTrue(workbook.contains("name=\"Sunday by Sunday\""))
        assertTrue(workbook.contains("name=\"By profile\""))
        val table = parts["xl/worksheets/sheet2.xml"]!!
        assertTrue(table.contains("Jan 11"))
        assertTrue(table.contains("<v>88</v>"))
    }
}
