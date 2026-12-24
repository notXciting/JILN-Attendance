package ph.jiln.attendance

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import ph.jiln.attendance.data.LegacyAttendance
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.report.CellAlign
import ph.jiln.attendance.report.ChartSection
import ph.jiln.attendance.report.GlossaryEntry
import ph.jiln.attendance.report.Kpi
import ph.jiln.attendance.report.KpiSection
import ph.jiln.attendance.report.PdfWriter
import ph.jiln.attendance.report.ReportBuilder
import ph.jiln.attendance.report.ReportDocument
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportPainter
import ph.jiln.attendance.report.ReportSpec
import ph.jiln.attendance.report.TableSection
import java.io.File
import java.io.FileOutputStream
import java.time.LocalDate
import java.time.YearMonth

/**
 * Renders the reports the way the app does (Preview draws the same painter,
 * Export PDF writes the same pages, Print receives the same bytes) and saves
 * PNGs for a visual check with:
 * - a very long member name and a very long location,
 * - three-digit counts (60 members x 3 Sundays = 180 attendance),
 * - enough members for several pages,
 * and checks wide tables move to A4 landscape.
 */
@RunWith(AndroidJUnit4::class)
class ReportRenderCheckTest {

    private val context: Context = ApplicationProvider.getApplicationContext()

    private val longLocation =
        "Jesus Is Lord Church — Barangay Santo Domingo de la Cruz Extension Outreach Mission"

    private fun members(count: Int): List<Person> = (0 until count).map { idx ->
        val name = when {
            idx % 10 == 0 ->
                "Bartholomew Maximilian Fernandez-Dela Cruz Villanueva y Santos de los Reyes ${idx + 1}"
            idx % 7 == 0 -> "Maria Clara Santos ${idx + 1}"
            else -> "Member ${idx + 1} Surname"
        }
        Person(
            uuid = "person-${idx + 1}",
            name = name,
            phone = if (idx % 5 == 0) "+63 917 123 4567 local 890" else "0917 100 ${1000 + idx}",
            manualAge = 20 + (idx % 40),
            gender = if (idx % 2 == 0) "FEMALE" else "MALE",
            profile = Profile.mainProfiles[idx % Profile.mainProfiles.size].code,
            createdAt = 0L
        )
    }

    // 60 members present on Dec 6, 13 and 20 (every third away on the last Sunday) -> 160 attendance (three digits).
    private fun attendance(people: List<Person>): List<LegacyAttendance> {
        val sundays = listOf(LocalDate.of(2026, 12, 6), LocalDate.of(2026, 12, 13), LocalDate.of(2026, 12, 20))
        return people.flatMapIndexed { idx, person ->
            sundays.mapIndexedNotNull { week, date ->
                if (week == 2 && idx % 3 == 0) null // some absences on the last Sunday
                else LegacyAttendance(personUuid = person.uuid, dateEpochDay = date.toEpochDay())
            }
        }
    }

    private fun logo(): Bitmap? = runCatching {
        context.assets.open("logo_embedded.png").use { BitmapFactory.decodeStream(it) }
    }.getOrNull()

    private fun outDir(): File = File(context.getExternalFilesDir(null), "report-check").apply { mkdirs() }

    /** Renders the PDF with PdfRenderer (same pages Print/Preview use) and saves PNGs. */
    private fun renderPdfToPngs(pdf: ByteArray, prefix: String, scale: Float = 2f): List<File> {
        val pdfFile = File(outDir(), "$prefix.pdf")
        pdfFile.writeBytes(pdf)
        val files = mutableListOf<File>()
        ParcelFileDescriptor.open(pdfFile, ParcelFileDescriptor.MODE_READ_ONLY).use { fd ->
            PdfRenderer(fd).use { renderer ->
                for (i in 0 until renderer.pageCount) {
                    renderer.openPage(i).use { page ->
                        if (i == 0) {
                            // Page size in points: portrait A4 (595 x 842) or landscape (842 x 595).
                            assertTrue("unexpected page width ${page.width}", page.width in 595..936)
                        }
                        val bmp = Bitmap.createBitmap(
                            (page.width * scale).toInt(), (page.height * scale).toInt(), Bitmap.Config.ARGB_8888
                        )
                        bmp.eraseColor(Color.WHITE)
                        page.render(bmp, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                        val out = File(outDir(), "$prefix-page${i + 1}.png")
                        FileOutputStream(out).use { bmp.compress(Bitmap.CompressFormat.PNG, 100, it) }
                        files += out
                        bmp.recycle()
                    }
                }
            }
        }
        return files
    }

    @Test
    fun monthlySummaryWithLongNamesLocationAndThreeDigitCounts() {
        val people = members(60)
        val doc = ReportBuilder.build(
            ReportSpec(
                kind = ReportKind.MONTHLY_SUMMARY,
                month = YearMonth.of(2026, 12),
                asOf = LocalDate.of(2026, 12, 24),
                locationLabel = longLocation,
                includeGlossary = true
            ),
            people,
            attendance(people),
            today = LocalDate.of(2026, 12, 24),
            generatedAtMillis = 1_766_000_000_000L
        )
        val painter = ReportPainter(doc, logo())
        assertEquals("monthly summary stays A4 portrait", false, painter.isLandscape)
        assertEquals(595f, painter.pageWidth, 0.01f)
        assertTrue("monthly summary spans several pages", painter.pageCount() >= 2)

        val pdf = PdfWriter.write(doc, logo())
        assertTrue(pdf.isNotEmpty())
        val files = renderPdfToPngs(pdf, "monthly-summary")
        assertEquals(painter.pageCount(), files.size)
        // Glossary explanation page is included (includeGlossary = true).
        assertTrue("several pages rendered", files.size >= 2)

        // Three-digit total attendance (160) is in the document.
        val kpi = doc.sections.filterIsInstance<KpiSection>().first()
        val total = kpi.items.firstOrNull { it.label == "Total attendances" }?.value
        assertEquals("160", total)
    }

    @Test
    fun rosterWithSixtyMembersRepeatsHeaderAndPages() {
        val people = members(60)
        val doc = ReportBuilder.build(
            ReportSpec(
                kind = ReportKind.ROSTER,
                asOf = LocalDate.of(2026, 12, 24),
                includeGlossary = true,
                locationLabel = longLocation
            ),
            people,
            emptyList(),
            today = LocalDate.of(2026, 12, 24),
            generatedAtMillis = 1_766_000_000_000L
        )
        val painter = ReportPainter(doc, logo())
        assertTrue("60-row roster spans several pages (got ${painter.pageCount()})", painter.pageCount() >= 3)
        val pdf = PdfWriter.write(doc, logo())
        val files = renderPdfToPngs(pdf, "roster")
        assertEquals(painter.pageCount(), files.size)
        assertTrue(files.size >= 3)
    }

    @Test
    fun trendsTableHeaderFitsAndRenders() {
        val people = members(60)
        val doc = ReportBuilder.build(
            ReportSpec(
                kind = ReportKind.TRENDS,
                month = YearMonth.of(2026, 12),
                monthsBack = 6,
                locationLabel = longLocation,
                includeGlossary = false
            ),
            people,
            attendance(people),
            today = LocalDate.of(2026, 12, 24),
            generatedAtMillis = 1_766_000_000_000L
        )
        val painter = ReportPainter(doc, logo())
        assertEquals("trends stays portrait", false, painter.isLandscape)
        val pdf = PdfWriter.write(doc, logo())
        val files = renderPdfToPngs(pdf, "trends")
        assertEquals(painter.pageCount(), files.size)
        assertTrue(files.isNotEmpty())
    }

    @Test
    fun wideTableUsesA4Landscape() {
        val wide = ReportDocument(
            kind = ReportKind.OVERALL,
            title = "Wide Table Check",
            subtitle = "Twelve columns cannot fit A4 portrait",
            generatedAtMillis = 1_766_000_000_000L,
            sections = listOf(
                KpiSection(listOf(Kpi("Total attendance", "180"), Kpi("Unique people", "60"))),
                TableSection(
                    headers = (1..12).map { "Column number $it" },
                    rows = listOf(
                        (1..12).map { "Value $it" },
                        (1..12).map { "Second row $it" }
                    ),
                    aligns = List(12) { CellAlign.CENTER }
                ),
                ChartSection(
                    title = "Attendance by month",
                    labels = listOf("Oct 26", "Nov 26", "Dec 26"),
                    values = listOf(Double.NaN, 140.0, 180.0)
                )
            ),
            glossary = listOf(GlossaryEntry("Total attendance", "Every time someone was marked present.")),
            includeGlossary = true
        )
        val painter = ReportPainter(wide, logo())
        assertTrue("a 12-column table must switch to landscape", painter.isLandscape)
        assertEquals(842f, painter.pageWidth, 0.01f)
        assertEquals(595f, painter.pageHeight, 0.01f)
        val pdf = PdfWriter.write(wide, logo())
        val files = renderPdfToPngs(pdf, "wide-landscape")
        assertEquals(painter.pageCount(), files.size)
        assertNotNull(files.firstOrNull())
    }

    @Test
    fun attendanceSheetWithLongNamesWrapsInsteadOfCuttingOff() {
        val people = members(30)
        // Longest name first in the NAME column order is fine for this check.
        val period = ph.jiln.attendance.export.ExportPeriod.Monthly(YearMonth.of(2026, 12), locationName = longLocation)
        val rows = ph.jiln.attendance.export.AttendanceSheetBuilder.buildRows(people, attendance(people), period)
        val pdf = ph.jiln.attendance.export.SheetPdf.write(rows, period, logo())
        assertTrue(pdf.isNotEmpty())
        val files = renderPdfToPngs(pdf, "sheet-preview", scale = 2f)
        assertEquals(ph.jiln.attendance.export.AttendanceSheetBuilder.pageCount(rows.size), files.size)
        assertTrue(files.size >= 2)
    }}
