package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.report.CellAlign
import ph.jiln.attendance.report.Kpi
import ph.jiln.attendance.report.KpiSection
import ph.jiln.attendance.report.PublicCopy
import ph.jiln.attendance.report.ReportAudience
import ph.jiln.attendance.report.ReportBuilder
import ph.jiln.attendance.report.ReportCsv
import ph.jiln.attendance.report.ReportDocument
import ph.jiln.attendance.report.ReportFormat
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportSetupState
import ph.jiln.attendance.report.ReportSpec
import ph.jiln.attendance.report.TableSection
import ph.jiln.attendance.report.reportSetupSummary
import java.time.LocalDate
import java.time.YearMonth

/**
 * Public copies (5.1): phone numbers, birthdays, ages and private notes are
 * hidden from every output and the file/cover is labelled "Public copy".
 */
class PublicCopyTest {

    private val today = LocalDate.of(2026, 3, 23)
    private val generatedAt = 1_772_000_000_000L

    private val members = listOf(
        Person(
            uuid = "ana", name = "Ana Reyes", phone = "09171234567",
            profile = Profile.YA.code, birthdateEpochDay = LocalDate.of(1990, 3, 10).toEpochDay(),
            createdAt = 0L, updatedAt = 0L
        ),
        Person(
            uuid = "bob", name = "Bob Tan", phone = "09189876543",
            profile = Profile.M.code, createdAt = 0L, updatedAt = 0L
        )
    )

    @Test
    fun `personal-detail headers are recognised and aggregates are not`() {
        for (header in listOf("Cellphone", "Phone", "Mobile", "Age", "Birthday", "Birthdate", "Notes", "Summary", "Next step", "Address", "Email")) {
            assertTrue("$header should be hidden", PublicCopy.isHiddenHeader(header))
        }
        for (header in listOf("Name", "Profile", "Attended", "Possible", "Rate", "Streak", "Share", "Gatherings", "Last attended", "Date", "No.", "Kind", "Status", "Assigned to")) {
            assertFalse("$header should stay", PublicCopy.isHiddenHeader(header))
        }
    }

    @Test
    fun `redact drops hidden columns and keeps weights and alignment in step`() {
        val doc = ReportDocument(
            kind = ReportKind.ROSTER,
            title = "Member Roster / Directory",
            subtitle = "All profiles · as of today",
            generatedAtMillis = generatedAt,
            sections = listOf(
                KpiSection(listOf(Kpi("Members", "2"))),
                TableSection(
                    title = "Members",
                    headers = listOf("No.", "Name", "Age", "Cellphone", "Status"),
                    rows = listOf(
                        listOf("1", "Ana Reyes", "36", "09171234567", "Active"),
                        listOf("2", "Bob Tan", "40", "09189876543", "Active")
                    ),
                    columnWeights = listOf(0.6f, 2f, 0.8f, 1.4f, 1f),
                    aligns = listOf(CellAlign.RIGHT, CellAlign.LEFT, CellAlign.RIGHT, CellAlign.LEFT, CellAlign.LEFT)
                )
            )
        )
        val redacted = PublicCopy.redact(doc)
        val table = redacted.sections.filterIsInstance<TableSection>().single()
        assertEquals(listOf("No.", "Name", "Status"), table.headers)
        assertEquals(listOf(listOf("1", "Ana Reyes", "Active"), listOf("2", "Bob Tan", "Active")), table.rows)
        assertEquals(listOf(0.6f, 2f, 1f), table.columnWeights)
        assertEquals(listOf(CellAlign.RIGHT, CellAlign.LEFT, CellAlign.LEFT), table.aligns)
        assertTrue(redacted.subtitle.endsWith(" · Public copy"))
        assertTrue(redacted.footnotes.any { it.startsWith("Public copy:") })
        // KPI tiles are untouched.
        assertEquals(listOf(Kpi("Members", "2")), redacted.sections.filterIsInstance<KpiSection>().single().items)
    }

    @Test
    fun `redact is idempotent and leaves documents without hidden columns alone apart from the label`() {
        val doc = ReportDocument(
            kind = ReportKind.TRENDS,
            title = "Attendance Trends",
            subtitle = "Last 6 months ending March 2026",
            generatedAtMillis = generatedAt,
            sections = listOf(
                TableSection(headers = listOf("Month", "Attendance"), rows = listOf(listOf("Mar", "20")))
            )
        )
        val once = PublicCopy.redact(doc)
        val twice = PublicCopy.redact(once)
        assertEquals(once, twice)
        assertEquals("Last 6 months ending March 2026 · Public copy", once.subtitle)
        assertEquals(1, once.footnotes.count { it.startsWith("Public copy:") })
        assertEquals(doc.sections, once.sections)
        // A table where every column is personal becomes a single empty placeholder.
        val allHidden = ReportDocument(
            kind = ReportKind.ROSTER, title = "T", subtitle = "S", generatedAtMillis = generatedAt,
            sections = listOf(TableSection(headers = listOf("Cellphone", "Birthday"), rows = listOf(listOf("0917", "1990-03-10"))))
        )
        val masked = PublicCopy.redact(allHidden).sections.filterIsInstance<TableSection>().single()
        assertEquals(listOf("Detail"), masked.headers)
        assertTrue(masked.rows.isEmpty())
    }

    @Test
    fun `public roster csv contains no phone numbers or personal columns`() {
        val spec = ReportSpec(
            kind = ReportKind.ROSTER,
            asOf = today,
            locationLabel = "Sto. Domingo"
        )
        val internal = ReportBuilder.build(spec, members, emptyList(), today, generatedAt)
        val internalCsv = String(ReportCsv.write(internal), Charsets.UTF_8)
        assertTrue(internalCsv.contains("09171234567"))
        assertTrue(internalCsv.contains("Cellphone"))
        assertTrue(internalCsv.contains("Age"))

        val publicDoc = PublicCopy.redact(internal)
        val publicCsv = String(ReportCsv.write(publicDoc), Charsets.UTF_8)
        assertFalse(publicCsv.contains("09171234567"))
        assertFalse(publicCsv.contains("09189876543"))
        assertFalse(publicCsv.contains("Cellphone"))
        assertFalse(publicCsv.contains("Age"))
        assertTrue(publicCsv.contains("Ana Reyes"))
        assertTrue(publicCsv.contains("Public copy"))
    }

    @Test
    fun `public report file name and setup summary are labelled`() {
        val internal = ReportSpec(kind = ReportKind.ROSTER, asOf = today, locationLabel = "Sto. Domingo")
        assertEquals(
            "JILN_Report_Roster_Sto_Domingo_2026-03-23.pdf",
            internal.fileName(ReportFormat.PDF)
        )
        val public = internal.copy(audience = ReportAudience.PUBLIC)
        assertEquals(
            "JILN_Report_Roster_Sto_Domingo_2026-03-23_Public.pdf",
            public.fileName(ReportFormat.PDF)
        )
        assertEquals(
            "JILN_Report_Roster_Sto_Domingo_2026-03-23_Public.xlsx",
            public.fileName(ReportFormat.XLSX)
        )
        val state = ReportSetupState(month = YearMonth.of(2026, 3), audience = ReportAudience.PUBLIC)
        assertEquals(
            "All profiles · archived hidden · as of today · Public copy",
            reportSetupSummary(ReportKind.ROSTER, state)
        )
        assertEquals(
            "All profiles · archived hidden · as of today",
            reportSetupSummary(ReportKind.ROSTER, state.copy(audience = ReportAudience.INTERNAL))
        )
    }

    @Test
    fun `only reports with personal columns offer a public copy`() {
        val withDetails = listOf(
            ReportKind.SUNDAY_SERVICE, ReportKind.ROSTER, ReportKind.FOLLOW_UP,
            ReportKind.FIRST_TIMER_RETENTION, ReportKind.CARE_STATUS,
            ReportKind.BIRTHDAY_CALENDAR, ReportKind.GATHERING_SUMMARY
        )
        for (kind in withDetails) {
            assertTrue("$kind should offer Public copy", PublicCopy.hidesDetails(kind))
        }
        val aggregatesOnly = listOf(
            ReportKind.MONTHLY_SUMMARY, ReportKind.TRENDS, ReportKind.OVERALL,
            ReportKind.MEMBER_ATTENDANCE_SUMMARY, ReportKind.DATA_QUALITY,
            ReportKind.ANNUAL_YEARBOOK
        )
        for (kind in aggregatesOnly) {
            assertFalse("$kind has nothing to hide", PublicCopy.hidesDetails(kind))
        }
        // A preset saved with Public copy on a numbers-only report is neither
        // labelled nor renamed as a public copy.
        val state = ReportSetupState(month = YearMonth.of(2026, 3), audience = ReportAudience.PUBLIC)
        assertEquals(
            "March 2026",
            reportSetupSummary(ReportKind.MONTHLY_SUMMARY, state)
        )
        val spec = ReportSpec(
            kind = ReportKind.TRENDS, month = YearMonth.of(2026, 3),
            audience = ReportAudience.PUBLIC, locationLabel = "Sto. Domingo"
        )
        assertEquals(
            "JILN_Report_Trends_Sto_Domingo_October_2025_to_March_2026.pdf",
            spec.fileName(ReportFormat.PDF)
        )
        // A report that does show personal columns still gets the tag.
        assertEquals(
            "JILN_Report_Roster_Sto_Domingo_2026-03-23_Public.pdf",
            ReportSpec(kind = ReportKind.ROSTER, asOf = today, audience = ReportAudience.PUBLIC, locationLabel = "Sto. Domingo")
                .fileName(ReportFormat.PDF)
        )
    }
}
