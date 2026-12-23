package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Test
import ph.jiln.attendance.data.LegacyAttendance
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonStatus
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.report.KpiSection
import ph.jiln.attendance.report.ReportBuilder
import ph.jiln.attendance.report.ReportDocument
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportSpec
import ph.jiln.attendance.report.TableSection
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** The rate divides Present by the members active on the same Sundays. */
class ReportRateBasisTest {

    private val today = LocalDate.of(2026, 12, 22)
    private val dec = YearMonth.of(2026, 12)
    private val sunday = LocalDate.of(2026, 12, 13)

    private fun millis(date: LocalDate): Long =
        date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun person(uuid: String, name: String, archivedAt: Long? = null): Person = Person(
        uuid = uuid,
        name = name,
        profile = Profile.YA.code,
        status = PersonStatus.MEMBER.name,
        isArchived = archivedAt != null,
        archivedAt = archivedAt,
        createdAt = 0L,
        updatedAt = 0L
    )

    private fun build(
        kind: ReportKind,
        members: List<Person>,
        attendance: List<LegacyAttendance>
    ): ReportDocument = ReportBuilder.build(
        ReportSpec(kind = kind, month = dec, sunday = sunday, asOf = today),
        members, attendance, today = today, generatedAtMillis = 0L
    )

    private fun kpis(doc: ReportDocument): Map<String, String> =
        doc.sections.filterIsInstance<KpiSection>().first().items.associate { it.label to it.value }

    private fun table(doc: ReportDocument, title: String): TableSection =
        doc.sections.filterIsInstance<TableSection>().first { it.title == title }

    private fun TableSection.value(row: List<String>, header: String): String =
        row[headers.indexOf(header)]

    @Test
    fun monthlyRateIsPresentOverActiveOnTheSameSunday() {
        // One member present on the Sunday but archived before month end.
        // The rate must divide by the members active on that Sunday (2),
        // not by a month-end count (1) mixed with Sunday marks.
        val archived = person("p-arch", "Archived Member", archivedAt = millis(LocalDate.of(2026, 12, 15)))
        val now = person("p-now", "Now Member")
        val attendance = listOf(
            LegacyAttendance(personUuid = archived.uuid, dateEpochDay = sunday.toEpochDay())
        )
        val doc = build(ReportKind.MONTHLY_SUMMARY, listOf(archived, now), attendance)
        assertEquals("50%", kpis(doc)["Attendance rate"])
        val row = table(doc, "Sunday by Sunday").rows.first { it[0].contains("December 13") }
        assertEquals("50%", table(doc, "Sunday by Sunday").value(row, "Attendance rate"))
    }

    @Test
    fun trendsRateIsPresentOverActiveOnTheSameSundays() {
        val archived = person("p-arch", "Archived Member", archivedAt = millis(LocalDate.of(2026, 12, 15)))
        val now = person("p-now", "Now Member")
        val attendance = listOf(
            LegacyAttendance(personUuid = archived.uuid, dateEpochDay = sunday.toEpochDay())
        )
        val doc = build(ReportKind.TRENDS, listOf(archived, now), attendance)
        val table = table(doc, "Month by month")
        val row = table.rows.first { it[0].startsWith("December 2026") }
        assertEquals("50%", table.value(row, "Attendance rate"))
    }
}
