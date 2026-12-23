package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.LegacyAttendance
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonStatus
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.report.KpiSection
import ph.jiln.attendance.report.ReportBuilder
import ph.jiln.attendance.report.ReportDocument
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportSpec
import ph.jiln.attendance.report.TableSection
import java.time.LocalDate
import java.time.YearMonth

/**
 * R6 follow-up rule: a home member who attended a Sunday service at
 * ANOTHER location is not absent. Sunday and Monthly show them as
 * "Attended elsewhere" so that
 *   Present + Attended elsewhere + Absent = Active members
 * and the rate is Present / Active members. Follow-up treats attendance at
 * any location as ending the absence streak and for "last attended".
 *
 * These tests use the planned `attendanceElsewhere` parameter of
 * [ReportBuilder.build]; they are red until that API lands.
 */
class ReportAttendedElsewhereTest {

    private val today = LocalDate.of(2026, 12, 22)
    private val dec = YearMonth.of(2026, 12)
    private val sunday = LocalDate.of(2026, 12, 13)

    private fun person(uuid: String, name: String, home: String?) = Person(
        uuid = uuid,
        name = name,
        profile = Profile.YA.code,
        status = PersonStatus.MEMBER.name,
        homeLocationUuid = home,
        createdAt = 0L,
        updatedAt = 0L
    )

    private val topasA = person("p-a", "Topas A", SyncIds.topasSogodUuid)
    private val topasB = person("p-b", "Topas B", SyncIds.topasSogodUuid)
    private val topasC = person("p-c", "Topas C", SyncIds.topasSogodUuid)
    private val members = listOf(topasA, topasB, topasC)

    private fun mark(person: Person, date: LocalDate) =
        LegacyAttendance(personUuid = person.uuid, dateEpochDay = date.toEpochDay())

    private fun build(
        kind: ReportKind,
        attendance: List<LegacyAttendance>,
        attendanceElsewhere: List<LegacyAttendance>,
        absentThreshold: Int = 3
    ): ReportDocument = ReportBuilder.build(
        ReportSpec(
            kind = kind,
            month = dec,
            // Follow-up is always "as of today" in the app; the Sunday picker
            // is only for the Sunday Service report.
            sunday = if (kind == ReportKind.FOLLOW_UP) null else sunday,
            asOf = today,
            locationUuid = SyncIds.topasSogodUuid,
            absentThreshold = absentThreshold
        ),
        members,
        attendance,
        today = today,
        generatedAtMillis = 0L,
        attendanceElsewhere = attendanceElsewhere
    )

    private fun kpis(doc: ReportDocument): Map<String, String> =
        doc.sections.filterIsInstance<KpiSection>().first().items.associate { it.label to it.value }

    private fun table(doc: ReportDocument, title: String): TableSection =
        doc.sections.filterIsInstance<TableSection>().first { it.title == title }

    private fun TableSection.rowContaining(cell: String): List<String> =
        rows.first { row -> row.any { it.contains(cell) } }

    private fun TableSection.value(row: List<String>, header: String): String =
        row[headers.indexOf(header)]

    private fun assertCountsAddUp(present: Int, elsewhere: Int, absent: Int, active: Int) {
        assertEquals(active, present + elsewhere + absent)
    }

    // -------------------------------------------------------- Sunday / Monthly

    @Test
    fun monthlyShowsAttendedElsewhereAndKeepsTheInvariant() {
        // Topas A present here; Topas B attended Main Church that Sunday;
        // Topas C has no mark anywhere.
        val doc = build(
            ReportKind.MONTHLY_SUMMARY,
            attendance = listOf(mark(topasA, sunday)),
            attendanceElsewhere = listOf(mark(topasB, sunday))
        )
        val table = table(doc, "Sunday by Sunday")
        val row = table.rowContaining("December 13")
        assertEquals("1", table.value(row, "Present"))
        assertEquals("1", table.value(row, "Attended elsewhere"))
        assertEquals("1", table.value(row, "Absent"))
        assertEquals("33%", table.value(row, "Attendance rate"))
        assertCountsAddUp(
            present = table.value(row, "Present").toInt(),
            elsewhere = table.value(row, "Attended elsewhere").toInt(),
            absent = table.value(row, "Absent").toInt(),
            active = 3
        )
        assertEquals("3", kpis(doc)["Active members"])
    }

    @Test
    fun sundayShowsAttendedElsewhereAndKeepsTheInvariant() {
        val doc = build(
            ReportKind.SUNDAY_SERVICE,
            attendance = listOf(mark(topasA, sunday)),
            attendanceElsewhere = listOf(mark(topasB, sunday))
        )
        val k = kpis(doc)
        assertEquals("3", k["Active members"])
        assertEquals("1", k["Present"])
        assertEquals("1", k["Attended elsewhere"])
        assertEquals("1", k["Absent"])
        assertEquals("33%", k["Attendance rate"])
        assertCountsAddUp(
            present = k.getValue("Present").toInt(),
            elsewhere = k.getValue("Attended elsewhere").toInt(),
            absent = k.getValue("Absent").toInt(),
            active = k.getValue("Active members").toInt()
        )
    }

    @Test
    fun aMarkAtBothLocationsCountsAsPresentHereNotElsewhere() {
        val doc = build(
            ReportKind.SUNDAY_SERVICE,
            attendance = listOf(mark(topasA, sunday)),
            attendanceElsewhere = listOf(mark(topasA, sunday))
        )
        val k = kpis(doc)
        assertEquals("1", k["Present"])
        assertEquals("0", k["Attended elsewhere"])
    }

    // ------------------------------------------------------------- follow-up

    @Test
    fun followUpAttendanceAtAnotherLocationEndsTheStreakAndIsLastAttended() {
        // Recorded Sundays Dec 6/13/20 (Topas C marked on each).
        // Topas A attended at Main Church on Dec 6 only: streak is
        // Dec 20 + Dec 13 = 2, and last attended must be Dec 6 (not Never).
        val recorded = listOf(
            mark(topasC, LocalDate.of(2026, 12, 6)),
            mark(topasC, LocalDate.of(2026, 12, 13)),
            mark(topasC, LocalDate.of(2026, 12, 20))
        )
        val doc = build(
            ReportKind.FOLLOW_UP,
            attendance = recorded,
            attendanceElsewhere = listOf(mark(topasA, LocalDate.of(2026, 12, 6))),
            absentThreshold = 2
        )
        val row = table(doc, "Persons to follow up").rowContaining("Topas A")
        assertEquals("Dec 6, 2026", table(doc, "Persons to follow up").value(row, "Last attended"))
        assertEquals("2", table(doc, "Persons to follow up").value(row, "Missed in a row"))
    }

    @Test
    fun followUpLatestAttendanceElsewhereClearsTheFlag() {
        val recorded = listOf(
            mark(topasC, LocalDate.of(2026, 12, 6)),
            mark(topasC, LocalDate.of(2026, 12, 13)),
            mark(topasC, LocalDate.of(2026, 12, 20))
        )
        val doc = build(
            ReportKind.FOLLOW_UP,
            attendance = recorded,
            attendanceElsewhere = listOf(mark(topasA, LocalDate.of(2026, 12, 20))),
            absentThreshold = 2
        )
        val allRows = doc.sections.filterIsInstance<TableSection>().flatMap { it.rows }
        assertTrue(allRows.none { it[1] == "Topas A" })
    }
}
