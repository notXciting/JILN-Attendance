package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.LegacyAttendance
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Gender
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.report.CellAlign
import ph.jiln.attendance.report.ChartSection
import ph.jiln.attendance.report.KpiSection
import ph.jiln.attendance.report.ParagraphSection
import ph.jiln.attendance.report.ReportCsv
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportSpec
import ph.jiln.attendance.report.TableSection
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

class ReportBuilderTest {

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
    private val newGuy = Person(
        uuid = "person-4", name = "New Guy", phone = "09170000004",
        profile = Profile.FT.code,
        createdAt = millis(LocalDate.of(2026, 12, 14))
    )
    private val oldArchived = Person(
        uuid = "person-5", name = "Old Archived", phone = "09170000005",
        manualAge = 55, gender = Gender.MALE.name, profile = Profile.M.code,
        createdAt = millis(LocalDate.of(2026, 11, 1)),
        isArchived = true,
        archivedAt = millis(LocalDate.of(2026, 12, 10))
    )
    private val members = listOf(ana, juan, kid, newGuy, oldArchived)

    private fun sunday(day: Int) = LocalDate.of(2026, 12, day)
    private fun rec(personUuid: Int, day: Int) =
        LegacyAttendance(personUuid = "person-$personUuid", dateEpochDay = sunday(day).toEpochDay())

    // Dec 6: Ana, Juan, Old | Dec 13: Ana, Juan | Dec 20: Ana | Dec 27: nobody
    private val attendance = listOf(
        rec(1, 6), rec(2, 6), rec(5, 6),
        rec(1, 13), rec(2, 13),
        rec(1, 20)
    )
    private val today = LocalDate.of(2026, 12, 16)
    private val dec = YearMonth.of(2026, 12)

    private fun build(spec: ReportSpec) =
        ph.jiln.attendance.report.ReportBuilder.build(spec, members, attendance, today = today, generatedAtMillis = 0L)

    private fun kpis(doc: ph.jiln.attendance.report.ReportDocument): Map<String, String> =
        doc.sections.filterIsInstance<KpiSection>().first().items.associate { it.label to it.value }

    private fun tables(doc: ph.jiln.attendance.report.ReportDocument): List<TableSection> =
        doc.sections.filterIsInstance<TableSection>()

    @Test
    fun `monthly summary counts unique, marks, averages and sunday rows`() {
        val doc = build(ReportSpec(ReportKind.MONTHLY_SUMMARY, month = dec, asOf = today))
        val k = kpis(doc)
        assertEquals("4", k["Active members"])   // Ana, Juan, Kid, New Guy (Old archived Dec 10)
        assertEquals("3", k["Unique attendees"]) // Ana, Juan, Old
        assertEquals("6", k["Total attendances"])
        assertEquals("2.0", k["Avg per Sunday"]) // 6 marks / 3 recorded Sundays
        assertEquals("3 of 4", k["Sundays recorded"])
        assertEquals("55%", k["Attendance rate"]) // 6 present / 11 active across the 3 recorded Sundays

        val sundayTable = tables(doc).first { it.title == "Sunday by Sunday" }
        assertEquals(4, sundayTable.rows.size)
        // Dec 6: 3 present, active = Ana/Juan/Kid/Old = 4 -> 1 absent, 75%
        assertEquals(listOf("3", "1", "0", "0", "75%"), sundayTable.rows[0].drop(1))
        // Dec 20: 1 present, active = Ana/Juan/Kid/New = 4 -> 25%
        assertEquals("25%", sundayTable.rows[2].last())
        assertTrue(sundayTable.rows[0][0].contains("December 6"))
        // Dec 27 is after today (Dec 16) and has no attendance: Upcoming, no absences or rate.
        assertEquals(listOf("Upcoming", "—", "—", "—", "—"), sundayTable.rows[3].drop(1))

        val byProfile = tables(doc).first { it.title == "By profile" }
        val menRow = byProfile.rows.first { it[0].startsWith("M ") }
        assertEquals("1", menRow[1]) // only Juan active at month end
        assertEquals("2", menRow[2]) // Juan + Old attended
        assertEquals("3", menRow[3]) // Juan x2 + Old x1

        val chart = doc.sections.filterIsInstance<ChartSection>().single()
        // Recorded Sundays plot a bar; the unrecorded future Sunday has none (NaN).
        assertEquals(3.0, chart.values[0], 0.001)
        assertEquals(2.0, chart.values[1], 0.001)
        assertEquals(1.0, chart.values[2], 0.001)
        assertTrue(chart.values[3].isNaN())
    }

    @Test
    fun `monthly summary past unrecorded sunday shows No record without absences or rate`() {
        // Viewed after all of December: Dec 27 is in the past but was never recorded.
        val later = LocalDate.of(2027, 1, 10)
        val doc = ph.jiln.attendance.report.ReportBuilder.build(
            ReportSpec(ReportKind.MONTHLY_SUMMARY, month = dec, asOf = later),
            members, attendance, today = later, generatedAtMillis = 0L
        )
        val sundayTable = tables(doc).first { it.title == "Sunday by Sunday" }
        assertEquals(listOf("No record", "—", "—", "—", "—"), sundayTable.rows[3].drop(1))
        val chart = doc.sections.filterIsInstance<ChartSection>().single()
        assertTrue(chart.values[3].isNaN())
        // Averages and rates only use recorded Sundays (still 3 of 4, avg 2.0, 55%).
        assertEquals("3 of 4", kpis(doc)["Sundays recorded"])
        assertEquals("2.0", kpis(doc)["Avg per Sunday"])
        assertEquals("55%", kpis(doc)["Attendance rate"])
    }

    @Test
    fun `sunday service report lists absentees with last attended`() {
        val doc = build(
            ReportSpec(ReportKind.SUNDAY_SERVICE, month = dec, sunday = sunday(13), asOf = today)
        )
        val k = kpis(doc)
        assertEquals("3", k["Active members"]) // Ana, Juan, Kid (New not yet created, Old archived)
        assertEquals("2", k["Present"])
        assertEquals("1", k["Absent"])
        assertEquals("67%", k["Attendance rate"])

        val absent = tables(doc).first { it.title?.startsWith("Absent members") == true }
        assertEquals(1, absent.rows.size)
        assertEquals("Kid One", absent.rows[0][0])
        assertEquals("Never", absent.rows[0][3])
    }

    @Test
    fun `sunday service counts members who attended before their creation date`() {
        // Restored/seeded members can carry attendance from before createdAt.
        val restored = Person(
            uuid = "person-9", name = "Restored Person", phone = "09170000009",
            manualAge = 40, gender = Gender.FEMALE.name, profile = Profile.W.code,
            createdAt = millis(LocalDate.of(2026, 12, 15))
        )
        val restoredAttendance = listOf(
            LegacyAttendance(personUuid = "person-9", dateEpochDay = sunday(6).toEpochDay()),
            LegacyAttendance(personUuid = "person-9", dateEpochDay = sunday(13).toEpochDay())
        )

        fun sundayKpis(sundayDate: LocalDate, member: Person = restored) =
            kpis(
                ph.jiln.attendance.report.ReportBuilder.build(
                    ReportSpec(ReportKind.SUNDAY_SERVICE, month = dec, sunday = sundayDate, asOf = today),
                    members = listOf(member),
                    attendance = restoredAttendance,
                    today = today,
                    generatedAtMillis = 0L
                )
            )

        val week1 = sundayKpis(sunday(6))
        assertEquals("1", week1["Active members"])
        assertEquals("1", week1["Present"])
        assertEquals("0", week1["Absent"])
        assertEquals("100%", week1["Attendance rate"])

        val week2 = sundayKpis(sunday(13))
        assertEquals("1", week2["Active members"])
        assertEquals("1", week2["Present"])

        val week3 = sundayKpis(sunday(20))
        assertEquals("1", week3["Active members"])
        assertEquals("0", week3["Present"])
        assertEquals("1", week3["Absent"])

        // Archived before the Sunday still wins over earlier attendance.
        val archived = restored.copy(
            isArchived = true,
            archivedAt = millis(sunday(10))
        )
        assertEquals("0", sundayKpis(sunday(13), archived)["Active members"])
    }

    @Test
    fun `roster groups by profile and honors archived + profile filters`() {
        val doc = build(ReportSpec(ReportKind.ROSTER, asOf = today))
        val table = tables(doc).single()
        assertEquals(4, table.rows.size)
        assertEquals(listOf("Juan Dela Cruz", "Ana Reyes", "Kid One", "New Guy"), table.rows.map { it[1] })
        assertEquals("40", table.rows[0][3])
        assertEquals("—", table.rows[3][3]) // New Guy: no age data

        val withArchived = build(ReportSpec(ReportKind.ROSTER, asOf = today, includeArchived = true))
        assertEquals(5, tables(withArchived).single().rows.size)

        val womenOnly = build(
            ReportSpec(ReportKind.ROSTER, asOf = today, profileFilter = Profile.W)
        )
        val womenRows = tables(womenOnly).single().rows
        assertEquals(1, womenRows.size)
        assertEquals("Ana Reyes", womenRows[0][1])
    }

    @Test
    fun `trends handle months with no recorded sundays`() {
        val doc = build(ReportSpec(ReportKind.TRENDS, month = dec, monthsBack = 2, asOf = today))
        val table = tables(doc).single()
        assertEquals(2, table.rows.size)
        assertEquals("0", table.rows[0][1])  // November: no Sunday recorded
        assertEquals("—", table.rows[0][3])  // average undefined
        assertEquals("2.0", table.rows[1][3]) // December: 6 marks / 3 Sundays

        // Only one month has records, so Best/Lowest stay "—" until two months do.
        val k = kpis(doc)
        assertEquals("2.0", k["Latest month avg"])
        assertEquals("—", k["Best month"])
        assertEquals("—", k["Lowest recorded month"])
        val chart = doc.sections.filterIsInstance<ChartSection>().single()
        assertTrue(chart.values[0].isNaN()) // November: no bar
        assertEquals(2.0, chart.values[1], 0.001)
    }

    @Test
    fun `trends show best and lowest only once two months have records`() {
        // November + December both get marks; the latest month is December.
        val novAttendance = listOf(
            LegacyAttendance(personUuid = "person-1", dateEpochDay = LocalDate.of(2026, 11, 1).toEpochDay()),
            LegacyAttendance(personUuid = "person-2", dateEpochDay = LocalDate.of(2026, 11, 8).toEpochDay()),
            LegacyAttendance(personUuid = "person-2", dateEpochDay = LocalDate.of(2026, 11, 15).toEpochDay()),
            LegacyAttendance(personUuid = "person-2", dateEpochDay = LocalDate.of(2026, 11, 22).toEpochDay())
        )
        val doc = ph.jiln.attendance.report.ReportBuilder.build(
            ReportSpec(ReportKind.TRENDS, month = dec, monthsBack = 2, asOf = today),
            members, attendance + novAttendance, today = today, generatedAtMillis = 0L
        )
        val k = kpis(doc)
        // November avg 4/4 = 1.0, December avg 6/3 = 2.0 -> Best Dec, Lowest Nov.
        assertTrue(k["Best month"]!!.contains("Dec 2026"))
        assertTrue(k["Lowest recorded month"]!!.contains("Nov 2026"))
    }

    @Test
    fun `follow-up says not enough records yet when recorded sundays are below threshold`() {
        val doc = build(
            ReportSpec(
                ReportKind.FOLLOW_UP, month = dec, sunday = sunday(27),
                absentThreshold = 5, asOf = today
            )
        )
        assertEquals("0", kpis(doc)["Members flagged"])
        assertTrue(tables(doc).isEmpty())
        val paragraph = doc.sections.filterIsInstance<ParagraphSection>().single().text
        assertTrue(paragraph.contains("Not enough records yet (3 of 5)"))
    }

    @Test
    fun `follow-up flags only streaks at or after threshold, ignoring pre-join sundays`() {
        val doc = build(
            ReportSpec(
                ReportKind.FOLLOW_UP, month = dec, sunday = sunday(27),
                absentThreshold = 2, asOf = today
            )
        )
        val tables = tables(doc)
        assertEquals(1, tables.size)
        val rows = tables.single().rows
        // Kid One missed all 3 recorded Sundays (Dec 6/13/20). New Guy joined Dec 14:
        // missed only Dec 20 -> streak 1 -> not flagged. Juan missed only Dec 20 -> 1.
        assertEquals(1, rows.size)
        assertEquals("Kid One", rows[0][1])
        assertEquals("3", rows[0].last())
        assertEquals("1", kpis(doc)["Members flagged"])
    }

    @Test
    fun `empty data still builds every report kind`() {
        val empty = ph.jiln.attendance.report.ReportBuilder.build(
            ReportSpec(ReportKind.MONTHLY_SUMMARY, month = dec, asOf = today),
            members = emptyList(), attendance = emptyList(), today = today, generatedAtMillis = 0L
        )
        assertEquals("0", kpis(empty)["Active members"])
        assertEquals("0.0", kpis(empty)["Avg per Sunday"])

        val emptyFollowUp = ph.jiln.attendance.report.ReportBuilder.build(
            ReportSpec(ReportKind.FOLLOW_UP, absentThreshold = 3, asOf = today),
            members = emptyList(), attendance = emptyList(), today = today, generatedAtMillis = 0L
        )
        assertEquals("0", kpis(emptyFollowUp)["Members flagged"])
    }

    @Test
    fun `csv has BOM, title line, header and escaped fields`() {
        val doc = build(ReportSpec(ReportKind.ROSTER, asOf = today))
        val csv = String(ReportCsv.write(doc), Charsets.UTF_8)
        assertTrue(csv.startsWith("\uFEFF"))
        assertTrue(csv.contains("Member Roster"))
        assertTrue(csv.contains("No.,Name,Profile,Age,Gender,Cellphone,Status"))
        assertTrue(csv.contains("Juan Dela Cruz"))

        val tricky = TableSection(
            headers = listOf("A,B", "Say \"hi\""),
            rows = listOf(listOf("x,y", "line1\nline2")),
            aligns = listOf(CellAlign.LEFT, CellAlign.LEFT)
        )
        assertEquals("\"A,B\",\"Say \"\"hi\"\"\"", ReportCsv.escape(tricky.headers[0]) + "," + ReportCsv.escape(tricky.headers[1]))
        assertEquals("\"x,y\"", ReportCsv.escape("x,y"))
        assertEquals("plain", ReportCsv.escape("plain"))
    }

    @Test
    fun `file names follow the report naming scheme`() {
        assertEquals(
            "JILN_Report_Monthly_Summary_Main_Church_December_2026.pdf",
            ReportSpec(ReportKind.MONTHLY_SUMMARY, month = dec, locationLabel = "Main Church").fileName(ph.jiln.attendance.report.ReportFormat.PDF)
        )
        assertEquals(
            "JILN_Report_Sunday_Main_Church_2026-12-13.csv",
            ReportSpec(ReportKind.SUNDAY_SERVICE, month = dec, sunday = sunday(13), locationLabel = "Main Church").fileName(ph.jiln.attendance.report.ReportFormat.CSV)
        )
        assertEquals(
            "JILN_Report_Trends_Main_Church_July_2026_to_December_2026.pdf",
            ReportSpec(ReportKind.TRENDS, month = dec, monthsBack = 6, locationLabel = "Main Church").fileName(ph.jiln.attendance.report.ReportFormat.PDF)
        )
        // DateUtils helpers the names rely on
        assertEquals("December 2026", DateUtils.formatMonthYear(dec))
    }
}
