package ph.jiln.attendance.data

import ph.jiln.attendance.report.GlossaryEntry
import ph.jiln.attendance.report.ReportBuilder
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/**
 * Attendance goals set by the user (0 = not set). Kept device-local in
 * SettingsRepository and surfaced on Home / Insights and as goal KPIs.
 */
data class AttendanceGoals(
    /** Target number of members present at a weekly service (month's average). */
    val weeklyAttendanceGoal: Int = 0,
    /** Target total member attendances in the current month. */
    val monthlyAttendanceGoal: Int = 0,
    /** Target attendance rate percent for the latest recorded service. */
    val rateTargetPercent: Int = 0
) {
    val isSet: Boolean get() = weeklyAttendanceGoal > 0 || monthlyAttendanceGoal > 0 || rateTargetPercent > 0
}

/** One recorded service: who was there and how big the expected base was. */
data class ServicePoint(
    val dateEpochDay: Long,
    /** Non-guest members marked present. */
    val present: Int,
    /** Non-guest members active on that date (the rate base). */
    val active: Int,
    /** Guests marked present. */
    val guests: Int,
    /** Anonymous walk-ins counted at the door. */
    val walkIns: Int,
    val ratePercent: Int?
)

/** Average attendance/rate over the last [window] recorded services vs earlier windows. */
data class TrendInsight(
    val window: Int,
    /** Recorded services in the previous comparison window (0 when none). */
    val previousCount: Int,
    /** Points in the window, oldest first. */
    val points: List<ServicePoint>,
    /** Average members present per recorded service in the window, or null without data. */
    val avgPresent: Double?,
    /** Average of the per-service rates in the window, or null. */
    val avgRatePercent: Double?,
    /** avgPresent minus the previous window's average (null when either side is empty). */
    val deltaPresent: Double?,
    /** avgRatePercent minus the previous window's average rate (null when either side is empty). */
    val deltaRate: Double?,
    /** Average present in the equivalent window a year earlier, or null. */
    val lastYearAvgPresent: Double?,
    /** Plain-language sentence, e.g. "Average attendance is 84, up 9 from the previous 8 services." */
    val sentence: String
)

enum class EngagementSegment(val label: String) {
    REGULAR("Regular"),
    OCCASIONAL("Occasional"),
    AT_RISK("At risk"),
    INACTIVE("Inactive")
}

data class SegmentSummary(
    val segment: EngagementSegment,
    val count: Int,
    val memberUuids: List<String>,
    val description: String
)

/** First-visit cohort for one month: what happened to the people who first came then. */
data class NewcomerCohort(
    val month: YearMonth,
    val firstVisits: Int,
    val returnedWithin30: Int,
    val twoPlusVisits: Int,
    val becameMember: Int
)

data class ProfileSlice(val code: String, val title: String, val count: Int)

/** One month of the 12-month trend (months without recorded services have avg null). */
data class MonthPoint(
    val month: YearMonth,
    val services: Int,
    val totalPresent: Int,
    val avgPresent: Double?,
    val avgRatePercent: Double?
)

data class CarePulse(
    val openTasks: Int,
    val contactedThisWeek: Int,
    val firstTimersAwaitingWelcome: Int
)

data class GoalProgress(
    val key: String,
    val label: String,
    val current: Int,
    val target: Int,
    val unit: String,
    /** Current as a percent of the target (can exceed 100). */
    val percentOfTarget: Int,
    val achieved: Boolean,
    val sentence: String
)

/** Everything the Insights / Pulse page shows. Pure data, computed locally. */
data class Insights(
    val today: LocalDate,
    /** Every recorded service, oldest first. */
    val services: List<ServicePoint>,
    val trend8: TrendInsight,
    val trend12: TrendInsight,
    val months: List<MonthPoint>,
    val segments: List<SegmentSummary>,
    val cohorts: List<NewcomerCohort>,
    val profileMix: List<ProfileSlice>,
    val bestMonth: MonthPoint?,
    val lowestMonth: MonthPoint?,
    val activeMembers: Int,
    val activeGuests: Int,
    val newMembersLast30: Int,
    val carePulse: CarePulse,
    val goals: List<GoalProgress>,
    /** One deterministic headline sentence for the top of the page. */
    val headline: String,
    val glossary: List<GlossaryEntry>
) {
    val hasData: Boolean get() = services.isNotEmpty()
}

/**
 * The Insights (Pulse) engine: deterministic, local, explainable numbers from
 * people, gatherings and attendance only. Shares its definitions with the
 * report builders (recorded service, active members on a date, rate base) so
 * the Pulse page and the reports never disagree.
 */
object InsightsEngine {

    const val DEFAULT_WINDOW = 8
    const val SEGMENT_WINDOW = 8
    const val REGULAR_RATE_PERCENT = 75

    fun build(
        today: LocalDate,
        people: List<Person>,
        gatherings: List<Gathering>,
        attendance: List<AttendanceRecord>,
        tasks: List<FollowUpTask> = emptyList(),
        contacts: List<ContactLog> = emptyList(),
        goals: AttendanceGoals = AttendanceGoals(),
        careSettings: CareSettings = CareSettings(),
        weeklyServiceDay: DayOfWeek = DayOfWeek.SUNDAY,
        zone: ZoneId = ZoneId.systemDefault()
    ): Insights {
        val recorded = MemberMetrics.recordedGatherings(gatherings, attendance)
        val alive = people.filter { it.deletedAt == null && it.mergedIntoUuid == null }
        val memberScope = alive.filter { !it.isGuest }
        val activeMembers = memberScope.filter { !it.isArchived }
        val activeGuests = alive.count { it.isGuest && !it.isArchived }

        val firstAttendanceDay = firstPresentDays(recorded)
        val guestUuids = alive.filter { it.isGuest }.map { it.uuid }.toSet()
        val services = servicePoints(today, recorded, memberScope, guestUuids, firstAttendanceDay)
        val trend8 = trend(services, DEFAULT_WINDOW, today)
        val trend12 = trend(services, 12, today)
        val months = monthPoints(today, services)
        val withData = months.filter { it.services > 0 && it.avgPresent != null }
        val bestMonth = withData.maxByOrNull { it.avgPresent ?: 0.0 }
        val lowestMonth = withData.minByOrNull { it.avgPresent ?: 0.0 }
        val segments = segments(today, recorded, activeMembers)
        val cohorts = cohorts(today, recorded, alive)
        val profileMix = profileMix(activeMembers)
        val newMembersLast30 = memberScope.count {
            it.createdAt > 0L && runCatching {
                Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate()
            }.getOrNull()?.let { d -> !d.isBefore(today.minusDays(29)) && !d.isAfter(today) } == true
        }
        val carePulse = CarePulse(
            openTasks = tasks.count { it.deletedAt == null && it.statusEnum == FollowUpStatus.OPEN },
            contactedThisWeek = contacts.count {
                it.deletedAt == null &&
                    it.at >= today.minusDays(6).atStartOfDay(zone).toInstant().toEpochMilli() &&
                    it.at <= today.plusDays(1).atStartOfDay(zone).toInstant().toEpochMilli() - 1
            },
            firstTimersAwaitingWelcome = CareRules.build(today, alive, gatherings, attendance, careSettings)
                .count { it.kind == CareKind.WELCOME_GUEST }
        )
        val goalProgress = goalProgress(today, months, services, goals)
        return Insights(
            today = today,
            services = services,
            trend8 = trend8,
            trend12 = trend12,
            months = months,
            segments = segments,
            cohorts = cohorts,
            profileMix = profileMix,
            bestMonth = bestMonth,
            lowestMonth = lowestMonth,
            activeMembers = activeMembers.size,
            activeGuests = activeGuests,
            newMembersLast30 = newMembersLast30,
            carePulse = carePulse,
            goals = goalProgress,
            headline = headline(trend8, weeklyServiceDay),
            glossary = glossary(weeklyServiceDay, goals)
        )
    }

    /** Earliest present day per person (for the active-on-date rule shared with reports). */
    private fun firstPresentDays(recorded: List<MemberMetrics.RecordedGathering>): Map<String, Long> {
        val out = mutableMapOf<String, Long>()
        for (g in recorded) {
            for (uuid in g.presentPersonUuids) {
                val existing = out[uuid]
                if (existing == null || g.dateEpochDay < existing) out[uuid] = g.dateEpochDay
            }
        }
        return out
    }

    private fun servicePoints(
        today: LocalDate,
        recorded: List<MemberMetrics.RecordedGathering>,
        memberScope: List<Person>,
        guestUuids: Set<String>,
        firstAttendanceDay: Map<String, Long>
    ): List<ServicePoint> = recorded.map { g ->
        val date = LocalDate.ofEpochDay(g.dateEpochDay)
        val presentUuids = g.presentPersonUuids
        val presentMembers = memberScope.count { it.uuid in presentUuids }
        val active = memberScope.count {
            it.uuid in presentUuids || ReportBuilder.isActiveOn(it, date, firstAttendanceDay)
        }
        val guests = presentUuids.count { it in guestUuids }
        ServicePoint(
            dateEpochDay = g.dateEpochDay,
            present = presentMembers,
            active = active,
            guests = guests,
            walkIns = g.gathering.walkInCount.coerceAtLeast(0),
            ratePercent = if (active == 0) null else ((presentMembers * 100.0) / active).toInt()
        )
    }

    /** Average attendance and rate over the last [window] recorded services. */
    fun trend(services: List<ServicePoint>, window: Int, today: LocalDate): TrendInsight {
        val points = services.takeLast(window)
        val avgPresent = points.map { it.present }.average().takeIf { points.isNotEmpty() }
        val rates = points.mapNotNull { it.ratePercent }
        val avgRate = rates.average().takeIf { rates.isNotEmpty() }
        val previous = services.dropLast(points.size).takeLast(window)
        val prevAvgPresent = previous.map { it.present }.average().takeIf { previous.isNotEmpty() }
        val prevRates = previous.mapNotNull { it.ratePercent }
        val prevAvgRate = prevRates.average().takeIf { prevRates.isNotEmpty() }
        val lastYearAvg = if (points.isEmpty()) null else {
            val end = LocalDate.ofEpochDay(points.last().dateEpochDay).minusYears(1)
            val start = end.minusDays(7L * (window - 1))
            val startDay = start.toEpochDay()
            val endDay = end.toEpochDay()
            val lastYear = services.filter { it.dateEpochDay in startDay..endDay }
            lastYear.map { it.present }.average().takeIf { lastYear.isNotEmpty() }
        }
        val sentence = trendSentence(points.size, avgPresent, avgPresent?.let { a -> prevAvgPresent?.let { p -> a - p } }, previous.size)
        return TrendInsight(
            window = window,
            previousCount = previous.size,
            points = points,
            avgPresent = avgPresent,
            avgRatePercent = avgRate,
            deltaPresent = if (avgPresent != null && prevAvgPresent != null) avgPresent - prevAvgPresent else null,
            deltaRate = if (avgRate != null && prevAvgRate != null) avgRate - prevAvgRate else null,
            lastYearAvgPresent = lastYearAvg,
            sentence = sentence
        )
    }

    private fun trendSentence(pointsCount: Int, avgPresent: Double?, delta: Double?, previousCount: Int): String {
        if (avgPresent == null) return "No recorded services yet."
        val base = "Average attendance is ${fmt(avgPresent)}"
        if (delta == null) return "$base over the last $pointsCount recorded services."
        val word = if (delta >= 0) "up" else "down"
        return "$base, $word ${fmt(kotlin.math.abs(delta))} from the previous $previousCount services."
    }

    /** Last 12 calendar months ending with [today]'s month. */
    fun monthPoints(today: LocalDate, services: List<ServicePoint>): List<MonthPoint> {
        val end = YearMonth.from(today)
        return (11 downTo 0).map { back ->
            val month = end.minusMonths(back.toLong())
            val inMonth = services.filter { YearMonth.from(LocalDate.ofEpochDay(it.dateEpochDay)) == month }
            val rates = inMonth.mapNotNull { it.ratePercent }
            MonthPoint(
                month = month,
                services = inMonth.size,
                totalPresent = inMonth.sumOf { it.present },
                avgPresent = inMonth.map { it.present }.average().takeIf { inMonth.isNotEmpty() },
                avgRatePercent = rates.average().takeIf { rates.isNotEmpty() }
            )
        }
    }

    /**
     * Engagement segments over the last [SEGMENT_WINDOW] recorded services for
     * active non-guest members (excused marks are skipped):
     * - Regular: attended at least 75% of the services they were expected at.
     * - At risk: came at least once, but missed both of the last two services
     *   (or attended within 30 days yet missed the window entirely).
     * - Occasional: came at least once and not at risk.
     * - Inactive: missed every service in the window.
     */
    fun segments(
        today: LocalDate,
        recorded: List<MemberMetrics.RecordedGathering>,
        activeMembers: List<Person>
    ): List<SegmentSummary> {
        val window = recorded.takeLast(SEGMENT_WINDOW)
        val recentCutoff = today.minusDays(30).toEpochDay()
        val lastTwo = window.takeLast(2)
        val buckets = EngagementSegment.entries.associateWith { mutableListOf<String>() }
        for (m in activeMembers) {
            val expected = window.filter { m.uuid !in it.excusedPersonUuids }
            if (expected.isEmpty() && window.isNotEmpty()) continue
            if (window.isEmpty()) continue
            val attended = expected.count { m.uuid in it.presentPersonUuids }
            val possible = expected.size
            val missedLastTwo = lastTwo.isNotEmpty() &&
                lastTwo.filter { m.uuid !in it.excusedPersonUuids }.let { l2 ->
                    l2.isNotEmpty() && l2.none { m.uuid in it.presentPersonUuids }
                }
            val attendedRecently = recorded.any {
                it.dateEpochDay >= recentCutoff && it.dateEpochDay <= today.toEpochDay() &&
                    m.uuid in it.presentPersonUuids
            }
            val segment = when {
                possible > 0 && attended * 100 >= REGULAR_RATE_PERCENT * possible -> EngagementSegment.REGULAR
                attended > 0 && window.size >= 2 && missedLastTwo -> EngagementSegment.AT_RISK
                attended > 0 -> EngagementSegment.OCCASIONAL
                attendedRecently -> EngagementSegment.AT_RISK
                else -> EngagementSegment.INACTIVE
            }
            buckets.getValue(segment).add(m.uuid)
        }
        return EngagementSegment.entries.map { seg ->
            val uuids = buckets.getValue(seg)
            SegmentSummary(
                segment = seg,
                count = uuids.size,
                memberUuids = uuids,
                description = when (seg) {
                    EngagementSegment.REGULAR -> "Attended at least $REGULAR_RATE_PERCENT% of the last $SEGMENT_WINDOW recorded services."
                    EngagementSegment.OCCASIONAL -> "Came at least once but under $REGULAR_RATE_PERCENT% of the last $SEGMENT_WINDOW recorded services."
                    EngagementSegment.AT_RISK -> "Attended recently but missed the last two recorded services."
                    EngagementSegment.INACTIVE -> "Missed every one of the last $SEGMENT_WINDOW recorded services."
                }
            )
        }
    }

    /**
     * First-visit cohorts for the last 6 months (ending with [today]'s month).
     * Everyone who first appears at a recorded service in the month, and how
     * many came back within 30 days, came twice or more, and are members now.
     */
    fun cohorts(
        today: LocalDate,
        recorded: List<MemberMetrics.RecordedGathering>,
        people: List<Person>
    ): List<NewcomerCohort> {
        val end = YearMonth.from(today)
        val months = (5 downTo 0).map { end.minusMonths(it.toLong()) }
        val visitsByPerson = mutableMapOf<String, MutableList<Long>>()
        for (g in recorded) {
            for (uuid in g.presentPersonUuids) {
                visitsByPerson.getOrPut(uuid) { mutableListOf() }.add(g.dateEpochDay)
            }
        }
        val byUuid = people.associateBy { it.uuid }
        data class Row(var firstVisits: Int = 0, var returned: Int = 0, var twoPlus: Int = 0, var members: Int = 0)
        val rows = months.associateWith { Row() }
        for ((uuid, days) in visitsByPerson) {
            val person = byUuid[uuid] ?: continue
            val first = days.minOrNull() ?: continue
            val month = YearMonth.from(LocalDate.ofEpochDay(first))
            val row = rows[month] ?: continue
            row.firstVisits++
            if (days.size >= 2) row.twoPlus++
            if (days.any { it > first && it - first <= 30 }) row.returned++
            if (!person.isGuest) row.members++
        }
        return months.map { m ->
            val r = rows.getValue(m)
            NewcomerCohort(m, r.firstVisits, r.returned, r.twoPlus, r.members)
        }
    }

    /** Active non-guest members by primary profile, biggest first. */
    fun profileMix(activeMembers: List<Person>): List<ProfileSlice> =
        Profile.entries.map { p ->
            ProfileSlice(p.code, p.title, activeMembers.count { it.profileEnum == p })
        }.filter { it.count > 0 }.sortedByDescending { it.count }

    /** Goal progress for the current month and the latest recorded service. */
    fun goalProgress(
        today: LocalDate,
        months: List<MonthPoint>,
        services: List<ServicePoint>,
        goals: AttendanceGoals
    ): List<GoalProgress> {
        if (!goals.isSet) return emptyList()
        val thisMonth = months.firstOrNull { it.month == YearMonth.from(today) }
        val out = mutableListOf<GoalProgress>()
        if (goals.weeklyAttendanceGoal > 0) {
            val target = goals.weeklyAttendanceGoal
            val avg = thisMonth?.avgPresent
            val current = avg?.let { kotlin.math.round(it).toInt() } ?: 0
            val pct = if (target > 0) ((avg ?: 0.0) * 100 / target).toInt() else 0
            out += GoalProgress(
                key = "weekly", label = "Weekly attendance goal", current = current, target = target,
                unit = "present per service", percentOfTarget = pct, achieved = (avg ?: 0.0) >= target,
                sentence = if (avg == null) "No recorded service this month yet (goal $target per service)."
                else "Average ${fmt(avg)} present per service this month, goal $target — $pct% of the goal."
            )
        }
        if (goals.monthlyAttendanceGoal > 0) {
            val target = goals.monthlyAttendanceGoal
            val total = thisMonth?.totalPresent ?: 0
            val pct = total * 100 / target
            out += GoalProgress(
                key = "monthly", label = "Monthly attendance goal", current = total, target = target,
                unit = "attendances this month", percentOfTarget = pct, achieved = total >= target,
                sentence = "$total attendances this month, goal $target — $pct% of the goal."
            )
        }
        if (goals.rateTargetPercent > 0) {
            val target = goals.rateTargetPercent
            val latest = services.lastOrNull()?.ratePercent
            val pct = if (latest != null) latest * 100 / target else 0
            out += GoalProgress(
                key = "rate", label = "Attendance rate target", current = latest ?: 0, target = target,
                unit = "%", percentOfTarget = pct, achieved = (latest ?: 0) >= target,
                sentence = if (latest == null) "No recorded service yet (target $target%)."
                else "Last service rate $latest%, target $target% — " +
                    if (latest >= target) "goal met." else "$pct% of the goal."
            )
        }
        return out
    }

    /**
     * Aggregate-only plain-text summary for the Android share sheet. Never
     * includes names or phone numbers: only counts, averages and sentences.
     */
    fun shareText(insights: Insights): String {
        val sb = StringBuilder()
        sb.append("Pulse — ").append(insights.today).append('\n')
        sb.append(insights.headline).append('\n')
        if (insights.hasData) {
            val t = insights.trend8
            sb.append("Last ${t.points.size} recorded services: ").append(
                t.avgPresent?.let { "${fmt(it)} per service" } ?: "no data"
            )
            t.avgRatePercent?.let { sb.append(", ${kotlin.math.round(it).toInt()}% average rate") }
            sb.append('\n')
            val seg = insights.segments.joinToString(" · ") { "${it.segment.label}: ${it.count}" }
            sb.append("Engagement: ").append(seg).append('\n')
            val visits = insights.cohorts.sumOf { it.firstVisits }
            val returned = insights.cohorts.sumOf { it.returnedWithin30 }
            val two = insights.cohorts.sumOf { it.twoPlusVisits }
            val members = insights.cohorts.sumOf { it.becameMember }
            sb.append("Newcomers (last 6 months): $visits first visits, $returned returned within 30 days, ")
                .append("$two came 2+ times, $members now members\n")
        }
        val care = insights.carePulse
        sb.append("Care: ${care.openTasks} open tasks · ${care.contactedThisWeek} contacted in 7 days · ")
            .append("${care.firstTimersAwaitingWelcome} awaiting welcome\n")
        for (goal in insights.goals) sb.append("Goal — ").append(goal.sentence).append('\n')
        return sb.toString().trimEnd()
    }

    /** CSV of the Pulse numbers: one row per recorded service, then the monthly trend. */
    fun csv(insights: Insights): String {
        val sb = StringBuilder()
        sb.append("Pulse,").append(insights.today).append('\n')
        sb.append(insights.headline.replace(",", ";")).append('\n')
        sb.append("\nRecorded service,Present members,Active members,Rate %,Guests,Walk-ins\n")
        for (s in insights.services) {
            sb.append(LocalDate.ofEpochDay(s.dateEpochDay)).append(',')
                .append(s.present).append(',').append(s.active).append(',')
                .append(s.ratePercent ?: "").append(',').append(s.guests).append(',')
                .append(s.walkIns).append('\n')
        }
        sb.append("\nMonth,Services,Total present,Avg present,Avg rate %\n")
        for (m in insights.months) {
            sb.append(m.month).append(',').append(m.services).append(',').append(m.totalPresent).append(',')
                .append(m.avgPresent?.let { fmt(it) } ?: "").append(',')
                .append(m.avgRatePercent?.let { fmt(it) } ?: "").append('\n')
        }
        sb.append("\nEngagement,Members\n")
        for (seg in insights.segments) sb.append(seg.segment.label).append(',').append(seg.count).append('\n')
        sb.append("\nCohort,First visits,Returned within 30 days,2+ visits,Members now\n")
        for (c in insights.cohorts) {
            sb.append(c.month).append(',').append(c.firstVisits).append(',').append(c.returnedWithin30).append(',')
                .append(c.twoPlusVisits).append(',').append(c.becameMember).append('\n')
        }
        sb.append("\nGoal,Current,Target,Percent of target,Achieved\n")
        for (g in insights.goals) {
            sb.append(g.label).append(',').append(g.current).append(',').append(g.target).append(',')
                .append(g.percentOfTarget).append(',').append(if (g.achieved) "yes" else "no").append('\n')
        }
        return sb.toString()
    }

    private fun headline(trend: TrendInsight, weeklyDay: DayOfWeek): String {
        if (trend.points.isEmpty()) return "Take attendance at a service and the Pulse page fills in here."
        val day = DateUtils.dayName(weeklyDay)
        // Weekly-day wording only shows when it is not the default Sunday,
        // so every existing Sunday narrative stays exactly as before.
        return if (weeklyDay == DayOfWeek.SUNDAY) trend.sentence
        else trend.sentence.replace("recorded services", "recorded $day services")
    }

    private fun fmt(value: Double): String =
        if (kotlin.math.abs(value - kotlin.math.round(value)) < 0.05) kotlin.math.round(value).toInt().toString()
        else "%.1f".format(java.util.Locale.US, value)

    private fun glossary(weeklyDay: DayOfWeek, goals: AttendanceGoals): List<GlossaryEntry> {
        val day = DateUtils.dayName(weeklyDay)
        return listOf(
            GlossaryEntry("Recorded service", "A gathering with at least one attendance mark. Services with no attendance taken are never counted as absences."),
            GlossaryEntry("Average attendance", "Members present at each recorded service, added up and divided by the number of recorded services. Guests and walk-ins have their own counts and are not in this average."),
            GlossaryEntry("Attendance rate", "Members present divided by the members expected at that service (active members on that date). Never more than 100%. Guests and walk-ins are not in the base."),
            GlossaryEntry("Regular", "Attended at least $REGULAR_RATE_PERCENT% of the last $SEGMENT_WINDOW recorded services they were expected at."),
            GlossaryEntry("Occasional", "Came at least once in the last $SEGMENT_WINDOW recorded services but under $REGULAR_RATE_PERCENT%."),
            GlossaryEntry("At risk", "Came recently (within 30 days) but missed both of the last two recorded services."),
            GlossaryEntry("Inactive", "Missed every one of the last $SEGMENT_WINDOW recorded services."),
            GlossaryEntry("Newcomer cohorts", "People grouped by the month of their first visit: how many returned within 30 days, came two or more times, and are members now (not guests)."),
            GlossaryEntry("Best / lowest month", "The months with the highest and lowest average attendance per recorded service in the last 12 months."),
            GlossaryEntry("Weekly service day", "The weekday your main weekly service falls on: $day (Settings → Weekly service day).")
        ) + if (goals.isSet) listOf(
            GlossaryEntry("Goals", "Targets you set in Settings → Attendance goals. Progress compares this month's numbers with the target; 100% or more means met.")
        ) else emptyList()
    }
}
