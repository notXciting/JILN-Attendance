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
 * Members who served are never absent.
 * - includeServing off: shown as "Serving", not Present or Absent;
 *   Present + Serving + Attended elsewhere + Absent = Active and
 *   Rate = Present / (Active - Serving).
 * - includeServing on: serving counts as Present.
 * - Follow-up: serving at any location ends the streak and counts for
 *   "last attended", whatever the toggle says.
 */
class ReportServingTest {

    private val today = LocalDate.of(2026, 12, 22)
    private val dec = YearMonth.of(2026, 12)
    private val sunday = LocalDate.of(2026, 12, 13)

    private fun person(uuid: String, name: String) = Person(
        uuid = uuid,
        name = name,
        profile = Profile.YA.code,
        status = PersonStatus.MEMBER.name,
        homeLocationUuid = SyncIds.topasSogodUuid,
        createdAt = 0L,
        updatedAt = 0L
    )

    private val a = person("p-a", "Member A")
    private val b = person("p-b", "Member B")
    private val c = person("p-c", "Member C")
    private val filler = person("p-filler", "Filler")

    private fun mark(person: Person, date: LocalDate, serving: Boolean = false) =
        LegacyAttendance(
            personUuid = person.uuid,
            dateEpochDay = date.toEpochDay(),
            isServing = serving
        )

    private fun build(
        kind: ReportKind,
        attendance: List<LegacyAttendance>,
        attendanceElsewhere: List<LegacyAttendance> = emptyList(),
        includeServing: Boolean = false,
        absentThreshold: Int = 3,
        members: List<Person> = listOf(a, b, c)
    ): ReportDocument = ReportBuilder.build(
        ReportSpec(
            kind = kind,
            month = dec,
            // Follow-up is always "as of today" in the app; the Sunday picker
            // is only for the Sunday Service report.
            sunday = if (kind == ReportKind.FOLLOW_UP) null else sunday,
            asOf = today,
            locationUuid = SyncIds.topasSogodUuid,
            includeServing = includeServing,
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

    // ------------------------------------------------------- Sunday, toggle off

    @Test
    fun sundayShowsServingSeparatelyAndRateExcludesServing() {
        // A present, B serving, C absent.
        val doc = build(
            ReportKind.SUNDAY_SERVICE,
            attendance = listOf(mark(a, sunday), mark(b, sunday, serving = true))
        )
        val k = kpis(doc)
        assertEquals("3", k["Active members"])
        assertEquals("1", k["Present"])
        assertEquals("1", k["Serving"])
        assertEquals("0", k["Attended elsewhere"])
        assertEquals("1", k["Absent"])
        assertEquals("50%", k["Attendance rate"]) // 1 / (3 - 1)
        assertEquals(
            k.getValue("Active members").toInt(),
            k.getValue("Present").toInt() + k.getValue("Serving").toInt() +
                k.getValue("Attended elsewhere").toInt() + k.getValue("Absent").toInt()
        )
    }

    @Test
    fun sundayCountsServingAsPresentWhenIncludeServingIsOn() {
        val doc = build(
            ReportKind.SUNDAY_SERVICE,
            attendance = listOf(mark(a, sunday), mark(b, sunday, serving = true)),
            includeServing = true
        )
        val k = kpis(doc)
        assertEquals("3", k["Active members"])
        assertEquals("2", k["Present"])
        // The separate Serving figure disappears: serving is part of Present.
        assertEquals(null, k["Serving"])
        assertEquals("1", k["Absent"])
        assertEquals("67%", k["Attendance rate"]) // 2 / 3
        assertEquals(
            k.getValue("Active members").toInt(),
            k.getValue("Present").toInt() +
                k.getValue("Attended elsewhere").toInt() + k.getValue("Absent").toInt()
        )
    }

    // ------------------------------------------------------ Monthly, toggle off

    @Test
    fun monthlyShowsServingColumnAndRateExcludesServing() {
        val doc = build(
            ReportKind.MONTHLY_SUMMARY,
            attendance = listOf(mark(a, sunday), mark(b, sunday, serving = true))
        )
        val t = table(doc, "Sunday by Sunday")
        val row = t.rowContaining("December 13")
        assertEquals("1", t.value(row, "Present"))
        assertEquals("1", t.value(row, "Serving"))
        assertEquals("0", t.value(row, "Attended elsewhere"))
        assertEquals("1", t.value(row, "Absent"))
        assertEquals("50%", t.value(row, "Attendance rate"))
        assertEquals(
            3,
            t.value(row, "Present").toInt() + t.value(row, "Serving").toInt() +
                t.value(row, "Attended elsewhere").toInt() + t.value(row, "Absent").toInt()
        )
    }

    @Test
    fun monthlyCountsServingAsPresentWhenIncludeServingIsOn() {
        val doc = build(
            ReportKind.MONTHLY_SUMMARY,
            attendance = listOf(mark(a, sunday), mark(b, sunday, serving = true)),
            includeServing = true
        )
        val t = table(doc, "Sunday by Sunday")
        val row = t.rowContaining("December 13")
        assertEquals("2", t.value(row, "Present"))
        assertEquals("1", t.value(row, "Absent"))
        assertEquals("67%", t.value(row, "Attendance rate"))
    }

    // ------------------------------------------------------------------ Trends

    @Test
    fun trendsRateExcludesServingFromTheDenominator() {
        // A present, B serving, C absent: 1 present over (3 - 1) counted.
        val doc = build(
            ReportKind.TRENDS,
            attendance = listOf(mark(a, sunday), mark(b, sunday, serving = true))
        )
        val t = table(doc, "Month by month")
        val row = t.rowContaining("December 2026")
        assertEquals("50%", t.value(row, "Attendance rate"))
    }

    // --------------------------------------------------------------- Follow-up

    @Test
    fun followUpServingAnywhereEndsTheStreakRegardlessOfToggle() {
        // Recorded Sundays Dec 6/13/20. B served elsewhere on Dec 6 only:
        // streak 2 (Dec 20, Dec 13), last attended Dec 6.
        val recorded = listOf(
            mark(filler, LocalDate.of(2026, 12, 6)),
            mark(filler, LocalDate.of(2026, 12, 13)),
            mark(filler, LocalDate.of(2026, 12, 20))
        )
        for (includeServing in listOf(false, true)) {
            val doc = build(
                ReportKind.FOLLOW_UP,
                attendance = recorded,
                attendanceElsewhere = listOf(mark(b, LocalDate.of(2026, 12, 6), serving = true)),
                includeServing = includeServing,
                absentThreshold = 2,
                members = listOf(a, b, c, filler)
            )
            val t = table(doc, "Persons to follow up")
            val row = t.rowContaining("Member B")
            assertEquals("Dec 6, 2026", t.value(row, "Last attended"))
            assertEquals("2", t.value(row, "Missed in a row"))
        }
    }

    @Test
    fun followUpLatestServingElsewhereClearsTheFlag() {
        val recorded = listOf(
            mark(filler, LocalDate.of(2026, 12, 6)),
            mark(filler, LocalDate.of(2026, 12, 13)),
            mark(filler, LocalDate.of(2026, 12, 20))
        )
        val doc = build(
            ReportKind.FOLLOW_UP,
            attendance = recorded,
            attendanceElsewhere = listOf(mark(b, LocalDate.of(2026, 12, 20), serving = true)),
            absentThreshold = 2,
            members = listOf(a, b, c, filler)
        )
        val rows = doc.sections.filterIsInstance<TableSection>().flatMap { it.rows }
        assertTrue(rows.none { it[1] == "Member B" })
    }
}
