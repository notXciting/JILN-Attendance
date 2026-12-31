package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.LegacyAttendance
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.report.OverallPeriod
import ph.jiln.attendance.report.PacketNudge
import ph.jiln.attendance.report.PacketRecipe
import ph.jiln.attendance.report.ReportBuilder
import ph.jiln.attendance.report.ReportExtras
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportPacketBuilder
import ph.jiln.attendance.report.ReportPacketSpec
import ph.jiln.attendance.report.ReportSpec
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/**
 * Report packets (5.1): recipes -> report specs, the page plan (cover,
 * contents, then each report), cover wording, the file name and the weekly
 * in-app nudge. Pure JVM tests.
 */
class ReportPacketTest {

    private val monday = LocalDate.of(2026, 3, 23)

    private fun spec(
        recipe: PacketRecipe = PacketRecipe.MONDAY_SHEPHERD,
        today: LocalDate = monday,
        weeklyDay: DayOfWeek = DayOfWeek.SUNDAY
    ) = ReportPacketSpec(recipe = recipe, today = today, weeklyServiceDay = weeklyDay)

    @Test
    fun `monday shepherd recipe lists the five weekly reports`() {
        val reportSpecs = ReportPacketBuilder.specs(spec())
        assertEquals(
            listOf(
                ReportKind.SUNDAY_SERVICE,
                ReportKind.FOLLOW_UP,
                ReportKind.FIRST_TIMER_RETENTION,
                ReportKind.CARE_STATUS,
                ReportKind.BIRTHDAY_CALENDAR
            ),
            reportSpecs.map { it.kind }
        )
        // "Latest weekly day" on Monday 23 Mar 2026 is Sunday 22 Mar.
        assertEquals(LocalDate.of(2026, 3, 22), reportSpecs[0].sunday)
        assertEquals(LocalDate.of(2026, 3, 22), reportSpecs[1].sunday)
        assertEquals(monday, reportSpecs[0].asOf)
        assertEquals(YearMonth.of(2026, 3), reportSpecs[2].month)
        assertEquals(3, reportSpecs[2].monthsBack)
        assertEquals(YearMonth.of(2026, 3), reportSpecs[4].month)
    }

    @Test
    fun `monday shepherd recipe follows a non-Sunday weekly service day`() {
        // Wednesday service day, today Thursday 26 Mar 2026 -> latest Wednesday 25 Mar.
        val wednesday = spec(today = LocalDate.of(2026, 3, 26), weeklyDay = DayOfWeek.WEDNESDAY)
        assertEquals(LocalDate.of(2026, 3, 25), wednesday.latestWeeklyDay)
        val reportSpecs = ReportPacketBuilder.specs(wednesday)
        assertEquals(LocalDate.of(2026, 3, 25), reportSpecs[0].sunday)
        assertEquals(DayOfWeek.WEDNESDAY, reportSpecs[0].weeklyServiceDay)
        assertEquals("Wednesday Service Report", ReportPacketBuilder.sectionTitles(wednesday).first())
    }

    @Test
    fun `monthly board and quarterly recipes follow the calendar`() {
        val board = ReportPacketBuilder.specs(spec(PacketRecipe.MONTHLY_BOARD))
        assertEquals(
            listOf(
                ReportKind.MONTHLY_SUMMARY,
                ReportKind.TRENDS,
                ReportKind.MEMBER_ATTENDANCE_SUMMARY,
                ReportKind.ROSTER
            ),
            board.map { it.kind }
        )
        assertEquals(12, board[1].monthsBack)
        assertEquals(12, board[2].monthsBack)
        assertEquals(monday, board[3].asOf)

        val quarterly = ReportPacketBuilder.specs(spec(PacketRecipe.QUARTERLY_REVIEW))
        assertEquals(
            listOf(
                ReportKind.OVERALL,
                ReportKind.FIRST_TIMER_RETENTION,
                ReportKind.MONTHLY_SUMMARY
            ),
            quarterly.map { it.kind }
        )
        val overall = quarterly[0]
        assertEquals(OverallPeriod.CUSTOM, overall.overallPeriod)
        assertEquals(LocalDate.of(2026, 1, 1), overall.startDate)
        assertEquals(monday, overall.endDate)
        assertEquals(3, quarterly[1].monthsBack)
    }

    @Test
    fun `quarter start follows the calendar quarter`() {
        assertEquals(LocalDate.of(2026, 1, 1), ReportPacketBuilder.quarterStart(LocalDate.of(2026, 2, 14)))
        assertEquals(LocalDate.of(2026, 4, 1), ReportPacketBuilder.quarterStart(LocalDate.of(2026, 5, 20)))
        assertEquals(LocalDate.of(2026, 7, 1), ReportPacketBuilder.quarterStart(LocalDate.of(2026, 8, 3)))
        assertEquals(LocalDate.of(2026, 10, 1), ReportPacketBuilder.quarterStart(LocalDate.of(2026, 11, 30)))
    }

    @Test
    fun `plan places reports after cover and contents`() {
        val plan = ReportPacketBuilder.plan(
            recipeTitle = "Monday Shepherd Packet",
            titles = listOf("A", "B", "C", "D", "E"),
            pageCounts = listOf(1, 2, 1, 3, 2)
        )
        assertEquals("Monday Shepherd Packet", plan.title)
        assertEquals(1, plan.coverPage)
        assertEquals(2, plan.firstContentsPage)
        assertEquals(1, plan.tocPages)
        assertEquals(3, plan.firstReportPage)
        assertEquals(listOf(3, 4, 6, 7, 10), plan.sections.map { it.startPage })
        assertEquals(listOf(1, 2, 1, 3, 2), plan.sections.map { it.pageCount })
        // cover + contents + 9 report pages
        assertEquals(11, plan.totalPages)
        assertTrue(plan.firstReportPage > plan.coverPage)
    }

    @Test
    fun `plan spills contents to a second page for long recipes`() {
        val titles = (1..ReportPacketBuilder.TOC_ROWS_PER_PAGE + 1).map { "Report $it" }
        val plan = ReportPacketBuilder.plan("Long packet", titles, List(titles.size) { 1 })
        assertEquals(2, plan.tocPages)
        assertEquals(4, plan.firstReportPage)
        assertEquals(4, plan.sections.first().startPage)
        assertEquals(3 + titles.size, plan.totalPages)
        // A zero page count is treated as one page so no report disappears.
        val guarded = ReportPacketBuilder.plan("Guarded", listOf("A", "B"), listOf(0, 2))
        assertEquals(listOf(1, 2), guarded.sections.map { it.pageCount })
        assertEquals(listOf(3, 4), guarded.sections.map { it.startPage })
    }

    @Test
    fun `plan rejects mismatched titles and counts`() {
        assertThrows(IllegalArgumentException::class.java) {
            ReportPacketBuilder.plan("Bad", listOf("A", "B"), listOf(1))
        }
    }

    @Test
    fun `file name and cover subtitle name the recipe period and location`() {
        assertEquals(
            "JILN_Packet_Monday_Shepherd_Sto_Domingo_2026-03-23.pdf",
            spec().fileName("Sto. Domingo")
        )
        assertEquals(
            "JILN_Packet_Monthly_Board_Location_2026-03-23.pdf",
            spec(PacketRecipe.MONTHLY_BOARD).fileName(null)
        )
        val shepherd = ReportPacketBuilder.coverSubtitle(spec(), "Sto. Domingo")
        assertTrue(shepherd.contains("Sunday service Mar 22, 2026"))
        assertTrue(shepherd.contains("March 2026"))
        assertTrue(shepherd.endsWith("Location: Sto. Domingo"))
        val board = ReportPacketBuilder.coverSubtitle(spec(PacketRecipe.MONTHLY_BOARD), null)
        assertEquals("March 2026 · 12-month view · Location: Location", board)
        val quarterly = ReportPacketBuilder.coverSubtitle(spec(PacketRecipe.QUARTERLY_REVIEW), "Topas Sogod")
        assertTrue(quarterly.contains("Quarter to date · Jan 1, 2026 – Mar 23, 2026"))
        assertTrue(quarterly.endsWith("Location: Topas Sogod"))
    }

    @Test
    fun `section titles match the weekly day wording`() {
        assertEquals(
            listOf(
                "Sunday Service Report",
                "Follow-up / Absentee Report",
                "First-Timer & Retention Report",
                "Care & Follow-up Status",
                "Birthday & Milestone Calendar"
            ),
            ReportPacketBuilder.sectionTitles(spec())
        )
        assertEquals(
            "Wednesday Service Report",
            ReportPacketBuilder.sectionTitles(spec(weeklyDay = DayOfWeek.WEDNESDAY)).first()
        )
    }

    @Test
    fun `nudge appears after the weekly service once a week`() {
        // Monday after a Sunday service, never suggested yet.
        assertTrue(PacketNudge.shouldShow(LocalDate.of(2026, 3, 23), DayOfWeek.SUNDAY, null))
        // Sunday itself (the service day) is too early; the rest of the week is not.
        assertFalse(PacketNudge.shouldShow(LocalDate.of(2026, 3, 22), DayOfWeek.SUNDAY, null))
        assertTrue(PacketNudge.shouldShow(LocalDate.of(2026, 3, 16), DayOfWeek.SUNDAY, null))
        assertTrue(PacketNudge.shouldShow(LocalDate.of(2026, 3, 21), DayOfWeek.SUNDAY, null))
        // Once handled this week it stays hidden until the next ISO week.
        val mondayKey = PacketNudge.weekKey(LocalDate.of(2026, 3, 23))
        assertEquals("2026-W13", mondayKey)
        assertFalse(PacketNudge.shouldShow(LocalDate.of(2026, 3, 23), DayOfWeek.SUNDAY, mondayKey))
        assertTrue(PacketNudge.shouldShow(LocalDate.of(2026, 3, 30), DayOfWeek.SUNDAY, mondayKey))
        // A Wednesday service nudges on Thursday, not on Wednesday.
        assertFalse(PacketNudge.shouldShow(LocalDate.of(2026, 3, 25), DayOfWeek.WEDNESDAY, null))
        assertTrue(PacketNudge.shouldShow(LocalDate.of(2026, 3, 26), DayOfWeek.WEDNESDAY, null))
        // A Saturday service nudges on Sunday (a new ISO week too).
        assertTrue(PacketNudge.shouldShow(LocalDate.of(2026, 3, 15), DayOfWeek.SATURDAY, "2026-W10"))
        assertFalse(PacketNudge.shouldShow(LocalDate.of(2026, 3, 15), DayOfWeek.SATURDAY, "2026-W11"))
    }

    private val members = listOf(
        Person(uuid = "ana", name = "Ana Reyes", phone = "0917", profile = Profile.YA.code, createdAt = 0L, updatedAt = 0L),
        Person(uuid = "bob", name = "Bob Tan", phone = "", profile = Profile.KKB.code, createdAt = 0L, updatedAt = 0L),
        Person(uuid = "cara", name = "Cara Lim", phone = "0918", profile = Profile.W.code, createdAt = 0L, updatedAt = 0L)
    )

    private val attendance = listOf(
        LocalDate.of(2026, 3, 1) to listOf("ana", "bob", "cara"),
        LocalDate.of(2026, 3, 8) to listOf("ana", "bob"),
        LocalDate.of(2026, 3, 15) to listOf("ana"),
        LocalDate.of(2026, 3, 22) to listOf("ana", "cara")
    ).flatMap { (date, people) ->
        people.map { LegacyAttendance(personUuid = it, dateEpochDay = date.toEpochDay()) }
    }

    @Test
    fun `every recipe builds non-empty documents from legacy data`() {
        val today = monday
        for (recipe in PacketRecipe.entries) {
            val packetSpec = spec(recipe = recipe, today = today)
            val reportSpecs = ReportPacketBuilder.specs(packetSpec)
            val documents = reportSpecs.map { reportSpec ->
                ReportBuilder.build(
                    spec = reportSpec,
                    members = members,
                    attendance = attendance,
                    today = today,
                    generatedAtMillis = 1_772_000_000_000L,
                    extras = ReportExtras()
                )
            }
            assertEquals(reportSpecs.size, documents.size)
            for (doc in documents) {
                assertTrue("$recipe ${doc.kind} title blank", doc.title.isNotBlank())
                assertTrue("$recipe ${doc.kind} has no sections", doc.sections.isNotEmpty())
            }
            val plan = ReportPacketBuilder.plan(
                recipeTitle = recipe.label,
                titles = documents.map { it.title },
                pageCounts = documents.map { 1 }
            )
            assertEquals(documents.size, plan.sections.size)
            assertEquals(plan.firstReportPage, plan.sections.first().startPage)
        }
    }

    @Test
    fun `weekly service day flows into every packet report spec`() {
        for (recipe in PacketRecipe.entries) {
            for (reportSpec in ReportPacketBuilder.specs(spec(recipe, weeklyDay = DayOfWeek.SATURDAY))) {
                assertEquals(recipe.name, DayOfWeek.SATURDAY, reportSpec.weeklyServiceDay)
                assertEquals(recipe.name, monday, reportSpec.asOf)
            }
        }
        // Unknown or default recipe fields stay stable.
        val default = ReportSpec(ReportKind.SUNDAY_SERVICE)
        assertEquals(DayOfWeek.SUNDAY, default.weeklyServiceDay)
    }
}
