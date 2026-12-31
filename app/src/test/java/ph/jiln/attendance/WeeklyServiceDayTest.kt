package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.CareKind
import ph.jiln.attendance.data.CareRules
import ph.jiln.attendance.data.CareSettings
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.GatheringType
import ph.jiln.attendance.data.Gender
import ph.jiln.attendance.data.HomeModel
import ph.jiln.attendance.data.LegacyAttendance
import ph.jiln.attendance.data.Location
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.ReportFilterMemory
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.report.ChartSection
import ph.jiln.attendance.report.KpiSection
import ph.jiln.attendance.report.ReportBuilder
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportSetupState
import ph.jiln.attendance.report.ReportSpec
import ph.jiln.attendance.report.TableSection
import ph.jiln.attendance.report.reportKindDescription
import ph.jiln.attendance.report.reportKindTitle
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Weekly service day: the weekly rhythm (Home, attendance calendar, weekly
 * exports, weekly reports, care wording) follows a configurable weekday whose
 * default is Sunday, so nothing changes for anyone who leaves it alone.
 */
class WeeklyServiceDayTest {

    private fun millis(date: LocalDate): Long =
        date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private val ana = Person(
        uuid = "person-1", name = "Ana Reyes", phone = "09170000001",
        manualAge = 38, gender = Gender.FEMALE.name, profile = Profile.W.code,
        createdAt = millis(LocalDate.of(2026, 11, 1))
    )
    private val juan = Person(
        uuid = "person-2", name = "Juan Dela Cruz", phone = "09170000002",
        manualAge = 40, gender = Gender.MALE.name, profile = Profile.M.code,
        createdAt = millis(LocalDate.of(2026, 11, 1))
    )
    private val kid = Person(
        uuid = "person-3", name = "Kid One", phone = "",
        manualAge = 9, profile = Profile.KIDS.code,
        createdAt = millis(LocalDate.of(2026, 11, 1))
    )
    private val members = listOf(ana, juan, kid)

    private fun wednesday(day: Int) = LocalDate.of(2026, 12, day) // Dec 2, 9, 16, 23, 30 are Wednesdays

    private fun rec(personUuid: Int, day: Int) =
        LegacyAttendance(personUuid = "person-$personUuid", dateEpochDay = wednesday(day).toEpochDay())

    // Wed Dec 2: Ana, Juan | Wed Dec 9: Ana, Juan | Wed Dec 16: Ana
    private val wednesdayAttendance = listOf(
        rec(1, 2), rec(2, 2),
        rec(1, 9), rec(2, 9),
        rec(1, 16)
    )

    // ---------------------------------------------------------------- DateUtils

    @Test
    fun weeklyDaysOfWednesdayDecember2026() {
        val days = DateUtils.weeklyDaysOf(YearMonth.of(2026, 12), DayOfWeek.WEDNESDAY)
        assertEquals(listOf(2, 9, 16, 23, 30), days.map { it.dayOfMonth })
        // The default stays Sunday.
        assertEquals(
            listOf(6, 13, 20, 27),
            DateUtils.weeklyDaysOf(YearMonth.of(2026, 12)).map { it.dayOfMonth }
        )
    }

    @Test
    fun nextWeeklyDayAndDefaultWeeklyDay() {
        val wed = DayOfWeek.WEDNESDAY
        assertEquals(LocalDate.of(2026, 12, 16), DateUtils.nextWeeklyDay(LocalDate.of(2026, 12, 14), wed))
        assertEquals(LocalDate.of(2026, 12, 16), DateUtils.nextWeeklyDay(LocalDate.of(2026, 12, 16), wed))
        assertEquals(LocalDate.of(2026, 12, 23), DateUtils.nextWeeklyDay(LocalDate.of(2026, 12, 17), wed))
        // Monday Dec 14 -> the latest Wednesday up to today (Dec 9), same convention as Sundays.
        assertEquals(LocalDate.of(2026, 12, 9), DateUtils.defaultWeeklyDay(YearMonth.of(2026, 12), wed, LocalDate.of(2026, 12, 14)))
        // On the day itself -> today.
        assertEquals(LocalDate.of(2026, 12, 9), DateUtils.defaultWeeklyDay(YearMonth.of(2026, 12), wed, LocalDate.of(2026, 12, 9)))
        // Before the first Wednesday (Dec 1) -> first Wednesday.
        assertEquals(LocalDate.of(2026, 12, 2), DateUtils.defaultWeeklyDay(YearMonth.of(2026, 12), wed, LocalDate.of(2026, 12, 1)))
    }

    @Test
    fun weekdayNamesAndWeeklyServiceTitle() {
        assertEquals("Sunday", DateUtils.dayName(DayOfWeek.SUNDAY))
        assertEquals("Wednesday", DateUtils.dayName(DayOfWeek.WEDNESDAY))
        assertEquals("Sundays", DateUtils.dayNamePlural(DayOfWeek.SUNDAY))
        assertEquals("Wednesdays", DateUtils.dayNamePlural(DayOfWeek.WEDNESDAY))
        assertEquals("Sunday Service", DateUtils.weeklyServiceTitle(LocalDate.of(2026, 12, 6)))
        assertEquals("Wednesday Service", DateUtils.weeklyServiceTitle(LocalDate.of(2026, 12, 9)))
    }

    // ------------------------------------------------------------ ReportBuilder

    @Test
    fun monthlySummaryWithWednesdayFollowsWednesdaysAndNamesThem() {
        val today = LocalDate.of(2026, 12, 16) // Wednesday
        val spec = ReportSpec(
            kind = ReportKind.MONTHLY_SUMMARY, month = YearMonth.of(2026, 12),
            asOf = today, weeklyServiceDay = DayOfWeek.WEDNESDAY
        )
        val doc = ReportBuilder.build(spec, members, wednesdayAttendance, today = today, generatedAtMillis = 0L)
        val k = doc.sections.filterIsInstance<KpiSection>().first().items.associate { it.label to it.value }
        // 5 Wednesdays in December 2026; 3 recorded (2 + 2 + 1 = 5 marks); 5 / 3 = 1.7.
        assertEquals("1.7", k["Avg per service"])
        assertEquals("3 of 5", k["Wednesdays recorded"])
        val table = doc.sections.filterIsInstance<TableSection>().first { it.title == "Week by week" }
        assertEquals(5, table.rows.size)
        assertEquals("Wednesday", table.headers[0])
        assertTrue(table.rows[0][0].contains("December 2"))
        // Dec 23 and Dec 30 are after today and unrecorded: Upcoming.
        assertEquals("Upcoming", table.rows[3][1])
        assertEquals("Upcoming", table.rows[4][1])
        val chart = doc.sections.filterIsInstance<ChartSection>().first { it.title == "Present per service" }
        assertEquals("DEC 2", chart.labels[0])
        assertEquals(2.0, chart.values[0], 0.001)
        assertEquals(2.0, chart.values[1], 0.001)
        assertEquals(1.0, chart.values[2], 0.001)
    }

    @Test
    fun monthlySummaryDefaultStaysSundayWorded() {
        val today = LocalDate.of(2026, 12, 16)
        val spec = ReportSpec(kind = ReportKind.MONTHLY_SUMMARY, month = YearMonth.of(2026, 12), asOf = today)
        val doc = ReportBuilder.build(spec, members, wednesdayAttendance, today = today, generatedAtMillis = 0L)
        val k = doc.sections.filterIsInstance<KpiSection>().first().items.associate { it.label to it.value }
        // With the default Sunday service, Wednesday marks are not counted at all.
        assertEquals("0.0", k["Avg per Sunday"])
        assertEquals("0 of 4", k["Sundays recorded"])
        assertTrue(doc.sections.filterIsInstance<TableSection>().any { it.title == "Sunday by Sunday" })
    }

    @Test
    fun reportFilterMemoryPicksTheWeeklyServiceDay() {
        val state = ReportSetupState(month = YearMonth.of(2026, 11), sunday = LocalDate.of(2026, 11, 1))
        val monday = LocalDate.of(2026, 12, 14)
        val refreshed = ReportFilterMemory.withCurrentPeriod(
            state, today = monday, weeklyServiceDay = DayOfWeek.WEDNESDAY
        )
        assertEquals(YearMonth.of(2026, 12), refreshed.month)
        // Monday Dec 14 with a Wednesday weekly service -> the latest Wednesday up to today (Dec 9).
        assertEquals(LocalDate.of(2026, 12, 9), refreshed.sunday)
    }

    // ---------------------------------------------------------------- HomeModel

    private fun gathering(uuid: String, date: LocalDate, typeUuid: String = SyncIds.sundayServiceTypeUuid) =
        Gathering(
            uuid = uuid, typeUuid = typeUuid, locationUuid = SyncIds.mainChurchUuid,
            dateEpochDay = date.toEpochDay(), title = "Gathering",
            createdAt = 0L, updatedAt = 0L
        )

    private fun person(uuid: String, name: String) = Person(
        uuid = uuid, name = name, phone = "", profile = Profile.YA.code,
        createdAt = 0L, updatedAt = 0L
    )

    private fun mark(personUuid: String, gatheringUuid: String) = AttendanceRecord(
        uuid = SyncIds.attendanceUuid(personUuid, gatheringUuid),
        personUuid = personUuid, gatheringUuid = gatheringUuid,
        createdAt = 0L, updatedAt = 0L
    )

    @Test
    fun homeFollowsWednesdayWhenConfigured() {
        val today = LocalDate.of(2026, 12, 16) // Wednesday
        val snap = HomeModel.build(
            today = today,
            location = Location.mainChurch(1L).copy(name = "JILN Nabua"),
            people = listOf(person("ana", "Ana Reyes")),
            gatherings = emptyList(),
            attendance = emptyList(),
            weeklyServiceDay = DayOfWeek.WEDNESDAY
        )
        // Wednesday today: this week's service is today, titled for the day.
        assertEquals(5, snap.monthSundays.size)
        assertEquals(listOf(2, 9, 16, 23, 30), snap.monthSundays.map { DateUtils.fromEpochDay(it.dateEpochDay).dayOfMonth })
        assertEquals("Wednesday Service", snap.thisSunday.title)
        assertTrue(snap.todayGathering != null)
        assertEquals(today.toEpochDay(), snap.todayGathering!!.dateEpochDay)
    }

    @Test
    fun homeDefaultStaysSunday() {
        val today = LocalDate.of(2026, 3, 11) // Wednesday
        val snap = HomeModel.build(
            today = today,
            location = Location.mainChurch(1L),
            people = listOf(person("ana", "Ana Reyes")),
            gatherings = emptyList(),
            attendance = emptyList()
        )
        // Sunday default: this week's Sunday is Mar 15, not today.
        assertEquals(LocalDate.of(2026, 3, 15).toEpochDay(), snap.thisSunday.dateEpochDay)
        assertEquals("Sunday Service", snap.thisSunday.title)
        assertTrue(snap.todayGathering == null)
        assertEquals(5, snap.monthSundays.size) // Mar 1, 8, 15, 22, 29
    }

    // ----------------------------------------------------------------- CareRules

    @Test
    fun careWordingSaysServicesNotSundays() {
        val d = listOf(1, 8, 15, 22).map { LocalDate.of(2026, 3, it) }
        val gatherings = d.mapIndexed { i, date -> gathering("g$i", date) }
        val anaP = person("ana", "Ana Reyes")
        val bobP = person("bob", "Bob Tan")
        // Bob attended Mar 1 then missed 3 in a row.
        val attendance = listOf(mark("bob", "g0"), mark("ana", "g1"), mark("ana", "g2"), mark("ana", "g3"))
        val items = CareRules.build(d.last(), listOf(anaP, bobP), gatherings, attendance)
        val absent = items.first { it.kind == CareKind.ABSENT_STREAK }
        assertEquals("bob", absent.personUuid)
        assertTrue(absent.detail, absent.detail.contains("Missed 3 recorded services in a row"))
    }

    // ----------------------------------------------------------------- catalog wording

    @Test
    fun reportCatalogFollowsWeeklyDay() {
        assertEquals("Sunday Service Report", reportKindTitle(ReportKind.SUNDAY_SERVICE, DayOfWeek.SUNDAY))
        assertEquals("Wednesday Service Report", reportKindTitle(ReportKind.SUNDAY_SERVICE, DayOfWeek.WEDNESDAY))
        assertEquals(ReportKind.MONTHLY_SUMMARY.title, reportKindTitle(ReportKind.MONTHLY_SUMMARY, DayOfWeek.WEDNESDAY))
        assertTrue(reportKindDescription(ReportKind.SUNDAY_SERVICE, DayOfWeek.WEDNESDAY).contains("one Wednesday"))
        assertTrue(reportKindDescription(ReportKind.TRENDS, DayOfWeek.WEDNESDAY).contains("average per service"))
        assertTrue(reportKindDescription(ReportKind.MONTHLY_SUMMARY, DayOfWeek.WEDNESDAY).contains("week-by-week"))
        assertEquals(ReportKind.TRENDS.description, reportKindDescription(ReportKind.TRENDS, DayOfWeek.SUNDAY))
    }
}
