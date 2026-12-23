package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.LegacyAttendance
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonStatus
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.report.KpiSection
import ph.jiln.attendance.report.ParagraphSection
import ph.jiln.attendance.report.ReportBuilder
import ph.jiln.attendance.report.ReportDocument
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportSpec
import ph.jiln.attendance.report.TableSection
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * R6 (P2.19 + P2.20): a location report counts only members whose home
 * location is that location (no home location counts under Main Church),
 * guests never count in the rate, and members attending from another
 * location are shown separately. Rates are Present / Active computed from
 * the same members on the same Sundays (never capped).
 */
class ReportLocationScopeTest {

    private val today = LocalDate.of(2026, 12, 22)
    private val dec = YearMonth.of(2026, 12)
    private val sunday = LocalDate.of(2026, 12, 13)

    private fun millis(date: LocalDate): Long =
        date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun person(
        uuid: String,
        name: String,
        home: String?,
        guest: Boolean = false,
        profile: Profile = Profile.YA,
        archivedAt: Long? = null
    ): Person = Person(
        uuid = uuid,
        name = name,
        phone = "",
        profile = profile.code,
        status = if (guest) PersonStatus.GUEST.name else PersonStatus.MEMBER.name,
        homeLocationUuid = home,
        isArchived = archivedAt != null,
        archivedAt = archivedAt,
        createdAt = 0L,
        updatedAt = 0L
    )

    private val topas = person("p-topas", "Topas Member", SyncIds.topasSogodUuid)
    private val main = person("p-main", "Main Member", SyncIds.mainChurchUuid)
    private val noHome = person("p-none", "No Home Member", null)
    private val guest = person("p-guest", "Guest One", SyncIds.topasSogodUuid, guest = true, profile = Profile.FT)
    private val allMembers = listOf(topas, main, noHome, guest)
    private val allAttendance = listOf(topas, main, guest)
        .map { LegacyAttendance(personUuid = it.uuid, dateEpochDay = sunday.toEpochDay()) }

    private fun build(
        kind: ReportKind,
        locationUuid: String,
        members: List<Person> = allMembers,
        attendance: List<LegacyAttendance> = allAttendance,
        absentThreshold: Int = 3
    ): ReportDocument = ReportBuilder.build(
        ReportSpec(
            kind = kind,
            month = dec,
            sunday = sunday,
            asOf = today,
            locationUuid = locationUuid,
            absentThreshold = absentThreshold
        ),
        members,
        attendance,
        today = today,
        generatedAtMillis = 0L
    )

    private fun kpis(doc: ReportDocument): Map<String, String> =
        doc.sections.filterIsInstance<KpiSection>().first().items.associate { it.label to it.value }

    private fun tables(doc: ReportDocument): List<TableSection> =
        doc.sections.filterIsInstance<TableSection>()

    private fun table(doc: ReportDocument, title: String): TableSection =
        tables(doc).first { it.title == title }

    private fun TableSection.rowContaining(cell: String): List<String> =
        rows.first { row -> row.any { it.contains(cell) } }

    private fun TableSection.value(row: List<String>, header: String): String =
        row[headers.indexOf(header)]

    private fun paragraphs(doc: ReportDocument): String =
        doc.sections.filterIsInstance<ParagraphSection>().joinToString(" ") { it.text }

    private fun sundayRow(doc: ReportDocument): List<String> =
        table(doc, "Sunday by Sunday").rowContaining("December 13")

    // ------------------------------------------------------- monthly summary

    @Test
    fun monthlyReportCountsOnlyMembersOfTheReportLocation() {
        val doc = build(ReportKind.MONTHLY_SUMMARY, SyncIds.topasSogodUuid)
        val k = kpis(doc)
        assertEquals("1", k["Active members"])
        assertEquals("1", k["Unique attendees"])
        assertEquals("1", k["Total attendances"])

        val table = table(doc, "Sunday by Sunday")
        val row = sundayRow(doc)
        assertEquals("1", table.value(row, "Present"))
        assertEquals("0", table.value(row, "Absent"))
        assertEquals("100%", table.value(row, "Attendance rate"))
    }

    @Test
    fun monthlyMainChurchReportCountsMembersWithNoHomeLocation() {
        val doc = build(ReportKind.MONTHLY_SUMMARY, SyncIds.mainChurchUuid)
        // Main Member + No Home Member; Topas Member belongs elsewhere.
        assertEquals("2", kpis(doc)["Active members"])
    }

    @Test
    fun monthlyReportShowsGuestsAndOtherLocationMembersSeparately() {
        val doc = build(ReportKind.MONTHLY_SUMMARY, SyncIds.topasSogodUuid)
        val text = paragraphs(doc)
        assertTrue(text, text.contains("Also present", ignoreCase = true))
        assertTrue(text, text.contains("1 guest"))
        assertTrue(text, text.contains("1 member from another location"))
    }

    // -------------------------------------------------------- sunday service

    @Test
    fun sundayServiceReportScopesActivePresentAbsentAndRate() {
        val doc = build(ReportKind.SUNDAY_SERVICE, SyncIds.topasSogodUuid)
        val k = kpis(doc)
        assertEquals("1", k["Active members"])
        assertEquals("1", k["Present"])
        assertEquals("0", k["Absent"])
        assertEquals("100%", k["Attendance rate"])
        // The guest is still shown, but in the separate guest figures.
        assertEquals("1", k["First-timers present"])
        val text = paragraphs(doc)
        assertTrue(text, text.contains("1 guest"))
        assertTrue(text, text.contains("1 member from another location"))
    }

    // ---------------------------------------------------------------- trends

    @Test
    fun trendsReportScopesMarksAndUniquePeople() {
        val doc = build(ReportKind.TRENDS, SyncIds.topasSogodUuid)
        val table = table(doc, "Month by month")
        val row = table.rowContaining("December 2026")
        assertEquals("1", table.value(row, "Marks"))
        assertEquals("1.0", table.value(row, "Avg / Sunday"))
        assertEquals("1", table.value(row, "Unique people"))
        assertEquals("100%", table.value(row, "Attendance rate"))
    }

    // ------------------------------------------------------------- follow-up

    @Test
    fun followUpReportOnlyFlagsMembersOfTheReportLocation() {
        val doc = build(
            ReportKind.FOLLOW_UP, SyncIds.topasSogodUuid,
            absentThreshold = 1
        )
        val rows = tables(doc).flatMap { it.rows }
        assertTrue(rows.none { it[1] == "Main Member" })
        assertTrue(rows.none { it[1] == "No Home Member" })
        assertEquals("0", kpis(doc)["Members flagged"])
    }

    // ---------------------------------------------------------------- roster

    @Test
    fun rosterShowsUnassignedMembersOnlyUnderMainChurch() {
        val topasDoc = build(ReportKind.ROSTER, SyncIds.topasSogodUuid, attendance = emptyList())
        assertEquals(listOf("Topas Member"), tables(topasDoc).single().rows.map { it[1] })

        val mainDoc = build(ReportKind.ROSTER, SyncIds.mainChurchUuid, attendance = emptyList())
        val mainNames = tables(mainDoc).single().rows.map { it[1] }
        assertTrue(mainNames.containsAll(listOf("Main Member", "No Home Member")))
        assertFalse(mainNames.contains("Topas Member"))
    }

    // ------------------------------------------------------------ rate basis

    @Test
    fun monthlyRateIsPresentOverActiveOnTheSameSunday() {
        // One member present on the Sunday but archived before month end.
        // The rate must divide by the members active on that Sunday (2),
        // not by a month-end count (1) mixed with Sunday marks.
        val archived = person(
            "p-arch", "Archived Member", SyncIds.topasSogodUuid,
            archivedAt = millis(LocalDate.of(2026, 12, 15))
        )
        val now = person("p-now", "Now Member", SyncIds.topasSogodUuid)
        val attendance = listOf(
            LegacyAttendance(personUuid = archived.uuid, dateEpochDay = sunday.toEpochDay())
        )
        val doc = build(
            ReportKind.MONTHLY_SUMMARY, SyncIds.topasSogodUuid,
            members = listOf(archived, now), attendance = attendance
        )
        assertEquals("50%", kpis(doc)["Attendance rate"])
        assertEquals("50%", table(doc, "Sunday by Sunday").value(sundayRow(doc), "Attendance rate"))
    }

    @Test
    fun trendsRateIsPresentOverActiveOnTheSameSundays() {
        val archived = person(
            "p-arch", "Archived Member", SyncIds.topasSogodUuid,
            archivedAt = millis(LocalDate.of(2026, 12, 15))
        )
        val now = person("p-now", "Now Member", SyncIds.topasSogodUuid)
        val attendance = listOf(
            LegacyAttendance(personUuid = archived.uuid, dateEpochDay = sunday.toEpochDay())
        )
        val doc = build(
            ReportKind.TRENDS, SyncIds.topasSogodUuid,
            members = listOf(archived, now), attendance = attendance
        )
        val table = table(doc, "Month by month")
        val row = table.rowContaining("December 2026")
        assertEquals("50%", table.value(row, "Attendance rate"))
    }

    // ------------------------------------------- glossary and CSV definitions

    @Test
    fun monthlyAndSundayGlossariesExplainAttendedElsewhere() {
        for (kind in listOf(ReportKind.MONTHLY_SUMMARY, ReportKind.SUNDAY_SERVICE)) {
            val doc = build(kind, SyncIds.topasSogodUuid)
            val terms = doc.glossary.associate { it.term to it.meaning }
            assertTrue("$kind missing Attended elsewhere", terms.containsKey("Attended elsewhere"))
            val rate = terms["Attendance rate"].orEmpty()
            assertTrue("$kind rate meaning must define Present over Active: $rate", rate.contains("Present"))
            assertTrue("$kind rate meaning must define Present over Active: $rate", rate.contains("Active"))
        }
    }

    @Test
    fun monthlyCsvIncludesAttendedElsewhereColumn() {
        val doc = build(ReportKind.MONTHLY_SUMMARY, SyncIds.topasSogodUuid)
        val csv = String(ph.jiln.attendance.report.ReportCsv.write(doc), Charsets.UTF_8)
        assertTrue(csv, csv.contains("Attended elsewhere"))
        assertTrue(csv, csv.contains("Serving"))
    }
}
