package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.AttendanceStatus
import ph.jiln.attendance.data.AttendanceGoals
import ph.jiln.attendance.data.ContactLog
import ph.jiln.attendance.data.EngagementSegment
import ph.jiln.attendance.data.FollowUpStatus
import ph.jiln.attendance.data.FollowUpTask
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.InsightsEngine
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.data.PersonStatus
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Insights (Pulse) engine: deterministic, local, explainable numbers. Fixture:
 * four recorded services in March 2026 with Ana, Bob, Cara, Dan (members) and
 * one guest, with hand-checkable attendance:
 *   Mar 1:  Ana, Bob, Cara     Mar 8:  Ana, Bob
 *   Mar 15: Ana                Mar 22: Ana, Cara, Guest
 */
class InsightsEngineTest {

    private val today = LocalDate.of(2026, 3, 25)

    private val ana = member("ana", "Ana Reyes")
    private val bob = member("bob", "Bob Tan")
    private val cara = member("cara", "Cara Lim")
    private val dan = member("dan", "Dan Cruz")
    private val guest = guest("guest1", "Grace Guest")
    private val people = listOf(ana, bob, cara, dan, guest)

    private val dates = listOf(1, 8, 15, 22).map { LocalDate.of(2026, 3, it) }
    private val gatherings = dates.mapIndexed { i, d ->
        Gathering(
            uuid = "g$i", typeUuid = SyncIds.sundayServiceTypeUuid,
            locationUuid = SyncIds.mainChurchUuid, dateEpochDay = d.toEpochDay(),
            title = "Sunday Service", createdAt = 0L, updatedAt = 0L
        )
    }
    private val attendance = listOf(
        mark("ana", "g0"), mark("bob", "g0"), mark("cara", "g0"),
        mark("ana", "g1"), mark("bob", "g1"),
        mark("ana", "g2"),
        mark("ana", "g3"), mark("cara", "g3"), mark("guest1", "g3")
    )

    private fun member(uuid: String, name: String) = Person(
        uuid = uuid, name = name, phone = "", profile = Profile.YA.code,
        createdAt = 0L, updatedAt = 0L
    )

    private fun guest(uuid: String, name: String) = Person(
        uuid = uuid, name = name, phone = "", profile = Profile.VISIT.code,
        status = PersonStatus.GUEST.name, createdAt = 0L, updatedAt = 0L
    )

    private fun mark(personUuid: String, gatheringUuid: String, status: AttendanceStatus = AttendanceStatus.PRESENT) =
        AttendanceRecord(
            uuid = SyncIds.attendanceUuid(personUuid, gatheringUuid),
            personUuid = personUuid, gatheringUuid = gatheringUuid,
            status = status.name, createdAt = 0L, updatedAt = 0L
        )

    private fun millisOf(date: LocalDate): Long =
        date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun build(
        tasks: List<FollowUpTask> = emptyList(),
        contacts: List<ContactLog> = emptyList(),
        goals: AttendanceGoals = AttendanceGoals(),
        weeklyDay: DayOfWeek = DayOfWeek.SUNDAY
    ) = InsightsEngine.build(
        today = today, people = people, gatherings = gatherings, attendance = attendance,
        tasks = tasks, contacts = contacts, goals = goals, weeklyServiceDay = weeklyDay
    )

    @Test
    fun servicePointsUseMembersOnlyAndOwnActiveBase() {
        val insights = build()
        assertEquals(4, insights.services.size)
        // Mar 1: 3 of 4 active members present -> 75%.
        val mar1 = insights.services[0]
        assertEquals(3, mar1.present)
        assertEquals(4, mar1.active)
        assertEquals(0, mar1.guests)
        assertEquals(75, mar1.ratePercent)
        // Mar 22: guest present, counted separately, never in the member numbers.
        val mar22 = insights.services[3]
        assertEquals(2, mar22.present)
        assertEquals(1, mar22.guests)
        assertEquals(50, mar22.ratePercent)
        // 8 marks (5 + 3) in the fixture: the guest is one of them, Dan none.
        assertEquals(listOf(3, 2, 1, 2), insights.services.map { it.present })
    }

    @Test
    fun trendWindowAveragesAndDeltas() {
        val insights = build()
        // Last 4 services: avg present 2.0, avg rate (75+50+25+50)/4 = 50.
        assertEquals(2.0, insights.trend8.avgPresent!!, 0.0001)
        assertEquals(50.0, insights.trend8.avgRatePercent!!, 0.0001)
        // No earlier services: no delta, plain sentence with the count.
        assertNull(insights.trend8.deltaPresent)
        assertEquals("Average attendance is 2 over the last 4 recorded services.", insights.trend8.sentence)
        assertEquals("Average attendance is 2 over the last 4 recorded services.", insights.headline)

        // Window of 2 against the previous 2: (1+2)/2 = 1.5 vs (3+2)/2 = 2.5.
        val two = InsightsEngine.trend(insights.services, 2, today)
        assertEquals(1.5, two.avgPresent!!, 0.0001)
        assertEquals(-1.0, two.deltaPresent!!, 0.0001)
        assertEquals(37.5, two.avgRatePercent!!, 0.0001)
        assertEquals(-25.0, two.deltaRate!!, 0.0001)
        assertEquals("Average attendance is 1.5, down 1 from the previous 2 services.", two.sentence)
        // No services a year before: nothing to compare.
        assertNull(two.lastYearAvgPresent)
    }

    @Test
    fun monthlyTrendCoversTwelveMonths() {
        val insights = build()
        assertEquals(12, insights.months.size)
        assertEquals(YearMonth.of(2025, 4), insights.months.first().month)
        assertEquals(YearMonth.of(2026, 3), insights.months.last().month)
        val march = insights.months.last()
        assertEquals(4, march.services)
        assertEquals(8, march.totalPresent)
        assertEquals(2.0, march.avgPresent!!, 0.0001)
        assertEquals(50.0, march.avgRatePercent!!, 0.0001)
        assertNull(insights.months.first().avgPresent)
        assertEquals(YearMonth.of(2026, 3), insights.bestMonth!!.month)
        assertEquals(YearMonth.of(2026, 3), insights.lowestMonth!!.month)
    }

    @Test
    fun segmentsSplitMembersByEngagement() {
        val insights = build()
        val bySegment = insights.segments.associate { it.segment to it.memberUuids }
        // Ana 4/4; Bob 2/4 missing the last two -> at risk; Cara 2/4, present last -> occasional; Dan none.
        assertEquals(listOf("ana"), bySegment[EngagementSegment.REGULAR])
        assertEquals(listOf("cara"), bySegment[EngagementSegment.OCCASIONAL])
        assertEquals(listOf("bob"), bySegment[EngagementSegment.AT_RISK])
        assertEquals(listOf("dan"), bySegment[EngagementSegment.INACTIVE])
        assertEquals(4, insights.segments.sumOf { it.count })
        // Guests never appear in member engagement segments.
        assertTrue(insights.segments.none { "guest1" in it.memberUuids })
    }

    @Test
    fun absentMarksDoNotCountAsPresentOrLeaveTheBase() {
        val withAbsence = attendance + mark("dan", "g3", AttendanceStatus.ABSENT)
        val insights = InsightsEngine.build(
            today = today, people = people, gatherings = gatherings, attendance = withAbsence
        )
        // Dan marked absent at Mar 22: still an active member (base unchanged)
        // and never present at any service.
        val last = insights.services[3]
        assertEquals(4, last.active)
        assertEquals(2, last.present)
        val danSegment = insights.segments.first { "dan" in it.memberUuids }.segment
        assertEquals(EngagementSegment.INACTIVE, danSegment)
    }

    @Test
    fun cohortsFollowFirstVisitMonth() {
        val insights = build()
        val march = insights.cohorts.last()
        assertEquals(YearMonth.of(2026, 3), march.month)
        // Six monthly cohorts ending with this month: October 2025 to March 2026.
        assertEquals(6, insights.cohorts.size)
        assertEquals(YearMonth.of(2025, 10), insights.cohorts.first().month)
        // Ana, Bob, Cara, Dan (no visit: never counted), Guest: first visits in March.
        // Dan never attended so not in a cohort; guests are counted in first visits.
        assertEquals(4, march.firstVisits)
        // Ana, Bob and Cara returned within 30 days; the guest has not.
        assertEquals(3, march.returnedWithin30)
        assertEquals(3, march.twoPlusVisits)
        // Members now (not guests): Ana, Bob, Cara.
        assertEquals(3, march.becameMember)
    }

    @Test
    fun profileMixAndActiveCounts() {
        val insights = build()
        assertEquals(4, insights.activeMembers)
        assertEquals(1, insights.activeGuests)
        assertEquals(listOf(Profile.YA.code), insights.profileMix.map { it.code })
        assertEquals(4, insights.profileMix.first().count)
    }

    @Test
    fun carePulseCountsTasksContactsAndWelcomes() {
        val tasks = listOf(
            FollowUpTask(uuid = "t1", personUuid = "bob", status = FollowUpStatus.OPEN.name, createdAt = 0L),
            FollowUpTask(uuid = "t2", personUuid = "bob", status = FollowUpStatus.DONE.name, createdAt = 0L),
            FollowUpTask(uuid = "t3", personUuid = "dan", status = FollowUpStatus.SNOOZED.name, createdAt = 0L)
        )
        val contacts = listOf(
            ContactLog(uuid = "c1", personUuid = "bob", at = millisOf(today.minusDays(1)), createdAt = 0L),
            ContactLog(uuid = "c2", personUuid = "bob", at = millisOf(today.minusDays(10)), createdAt = 0L)
        )
        val pulse = build(tasks = tasks, contacts = contacts).carePulse
        assertEquals(1, pulse.openTasks)
        assertEquals(1, pulse.contactedThisWeek)
        // The guest's first visit was three days ago: one welcome awaiting.
        assertEquals(1, pulse.firstTimersAwaitingWelcome)
    }

    @Test
    fun goalsShowProgressAgainstThisMonth() {
        val goals = AttendanceGoals(
            weeklyAttendanceGoal = 3, monthlyAttendanceGoal = 10, rateTargetPercent = 50
        )
        val insights = build(goals = goals)
        val byKey = insights.goals.associateBy { it.key }
        // Weekly: average 2.0 present per service vs goal 3 -> 66%.
        assertEquals(2, byKey.getValue("weekly").current)
        assertEquals(3, byKey.getValue("weekly").target)
        assertEquals(66, byKey.getValue("weekly").percentOfTarget)
        assertFalse(byKey.getValue("weekly").achieved)
        // Monthly: 8 attendances vs goal 10 -> 80%.
        assertEquals(8, byKey.getValue("monthly").current)
        assertEquals(80, byKey.getValue("monthly").percentOfTarget)
        // Rate: last service 50% meets the 50% target.
        assertEquals(50, byKey.getValue("rate").current)
        assertEquals(100, byKey.getValue("rate").percentOfTarget)
        assertTrue(byKey.getValue("rate").achieved)
        // No goals, no goal cards.
        assertTrue(build().goals.isEmpty())
        assertNotNull(insights.goals.firstOrNull { it.sentence.contains("goal") })
    }

    @Test
    fun emptyDataIsSafe() {
        val insights = InsightsEngine.build(
            today = today, people = people, gatherings = emptyList(), attendance = emptyList()
        )
        assertFalse(insights.hasData)
        assertTrue(insights.services.isEmpty())
        assertEquals(0, insights.trend8.points.size)
        assertNull(insights.trend8.avgPresent)
        assertEquals("No recorded services yet.", insights.trend8.sentence)
        assertEquals("Take attendance at a service and the Pulse page fills in here.", insights.headline)
        assertTrue(insights.segments.all { it.count == 0 })
        assertNull(insights.bestMonth)
        assertTrue(insights.cohorts.all { it.firstVisits == 0 })
    }

    @Test
    fun weeklyServiceDayWordingOnlyChangesForNonSunday() {
        val wed = build(weeklyDay = DayOfWeek.WEDNESDAY)
        assertEquals("Average attendance is 2 over the last 4 recorded Wednesday services.", wed.headline)
        assertTrue(wed.glossary.any { it.term == "Weekly service day" && it.meaning.contains("Wednesday") })
    }

    @Test
    fun shareTextIsAggregateOnlyAndCsvHasEveryNumber() {
        val goals = AttendanceGoals(weeklyAttendanceGoal = 3, monthlyAttendanceGoal = 10, rateTargetPercent = 50)
        val insights = build(goals = goals)
        val text = InsightsEngine.shareText(insights)
        assertTrue(text.startsWith("Pulse — 2026-03-25"))
        assertTrue(text.contains(insights.headline))
        assertTrue(text.contains("Last 4 recorded services: 2 per service, 50% average rate"))
        assertTrue(text.contains("Engagement: Regular: 1 · Occasional: 1 · At risk: 1 · Inactive: 1"))
        assertTrue(text.contains("Newcomers (last 6 months): 4 first visits, 3 returned within 30 days, 3 came 2+ times, 3 now members"))
        assertTrue(text.contains("Care: 0 open tasks"))
        assertTrue(text.contains("Goal — "))
        // No names ever reach the share sheet.
        for (name in listOf("Ana", "Bob", "Cara", "Dan", "Grace")) assertFalse(text.contains(name))

        val csv = InsightsEngine.csv(insights)
        assertTrue(csv.startsWith("Pulse,2026-03-25\n"))
        assertTrue(csv.contains("\nRecorded service,Present members,Active members,Rate %,Guests,Walk-ins\n"))
        assertTrue(csv.contains("\n2026-03-01,3,4,75,0,0\n"))
        assertTrue(csv.contains("\n2026-03-22,2,4,50,1,0\n"))
        assertTrue(csv.contains("\n2026-03,4,8,2,50\n"))
        assertTrue(csv.contains("\nRegular,1\nOccasional,1\nAt risk,1\nInactive,1\n"))
        assertTrue(csv.contains("\n2026-03,4,3,3,3\n"))
        assertTrue(csv.contains("\nWeekly attendance goal,2,3,66,no\n"))
        for (name in listOf("Ana", "Bob", "Cara", "Dan", "Grace")) assertFalse(csv.contains(name))
        // Every row has the same column count as its header.
        val sections = csv.split("\n\n").drop(1)
        assertTrue(sections.size >= 5)
        for (section in sections) {
            val rows = section.trim().split("\n")
            val cols = rows.first().split(",").size
            for (row in rows) assertEquals(cols, row.split(",").size)
        }
    }
}
