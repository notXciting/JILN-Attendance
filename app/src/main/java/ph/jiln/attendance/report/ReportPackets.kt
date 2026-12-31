package ph.jiln.attendance.report

import ph.jiln.attendance.data.DateUtils
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.TemporalAdjusters
import java.time.temporal.WeekFields

/**
 * A ready-made bundle of reports ("packet") that one tap turns into a single
 * paginated PDF: cover page, contents page and then each report laid out
 * exactly as it is on its own (same painter, same headers and footers).
 */
enum class PacketRecipe(val label: String, val blurb: String, val fileLabel: String) {
    MONDAY_SHEPHERD(
        label = "Monday Shepherd Packet",
        blurb = "Latest weekly service report, follow-up list, first-timers, care status, birthdays for this month.",
        fileLabel = "Monday_Shepherd"
    ),
    MONTHLY_BOARD(
        label = "Monthly Board Packet",
        blurb = "Month summary, 12-month trends, member attendance summary and the roster.",
        fileLabel = "Monthly_Board"
    ),
    QUARTERLY_REVIEW(
        label = "Quarterly Review",
        blurb = "Quarter-to-date overall attendance, retention and the profile mix.",
        fileLabel = "Quarterly_Review"
    )
}

/**
 * Everything a packet needs besides the data: which recipe, which day "today"
 * is (pure and testable), and the optional cover block. The location label is
 * filled in by the repository when the packet is built.
 */
data class ReportPacketSpec(
    val recipe: PacketRecipe = PacketRecipe.MONDAY_SHEPHERD,
    val today: LocalDate = LocalDate.now(),
    val weeklyServiceDay: DayOfWeek = DayOfWeek.SUNDAY,
    /** Free-text cover notes; blank hides the notes block. */
    val notes: String = "",
    /** "Prepared by" line; blank hides it. */
    val preparedBy: String = "",
    /** Cover shows the attendance goals set in Settings when any is set. */
    val includeGoalProgress: Boolean = true
) {
    /** Latest weekly service day on or before [today] (this week's service). */
    val latestWeeklyDay: LocalDate
        get() = today.with(TemporalAdjusters.previousOrSame(weeklyServiceDay))

    /** "JILN_Packet_<recipe>_<location>_<date>.pdf" */
    fun fileName(locationLabel: String? = null): String {
        val loc = ReportLocationLabel.fileSafe(locationLabel ?: "Location")
        return "JILN_Packet_${recipe.fileLabel}_${loc}_$today.pdf"
    }
}

/** One report inside the packet: its title and where it starts (1-based pages). */
data class PacketSectionRef(val title: String, val startPage: Int, val pageCount: Int)

/**
 * Page layout of a packet, computed from the recipes' documents without any
 * rendering: page 1 is the cover, the contents take [tocPages] pages, then
 * each report follows page after page.
 */
data class ReportPacketPlan(
    val title: String,
    val sections: List<PacketSectionRef>,
    val tocPages: Int
) {
    val coverPage: Int get() = 1
    val firstContentsPage: Int get() = 2
    val firstReportPage: Int get() = 2 + tocPages
    val totalPages: Int get() = firstReportPage - 1 + sections.sumOf { it.pageCount }
}

/** Pure builder: recipe -> report specs, and page counts -> packet plan. */
object ReportPacketBuilder {

    /** Contents rows per page; the contents continue on another page past this. */
    const val TOC_ROWS_PER_PAGE = 14

    /**
     * The reports in a recipe, in reading order. Relative periods (this month,
     * the latest weekly service, this quarter-to-date) stay live: they are
     * resolved from [ReportPacketSpec.today] each time the packet is made.
     */
    fun specs(spec: ReportPacketSpec): List<ReportSpec> {
        val day = spec.weeklyServiceDay
        val today = spec.today
        val currentMonth = YearMonth.from(today)
        fun report(
            kind: ReportKind,
            month: YearMonth = currentMonth,
            sunday: LocalDate? = null,
            monthsBack: Int = 6,
            overallPeriod: OverallPeriod = OverallPeriod.MONTHLY,
            startDate: LocalDate? = null,
            endDate: LocalDate? = null
        ) = ReportSpec(
            kind = kind,
            month = month,
            sunday = sunday,
            weeklyServiceDay = day,
            asOf = today,
            monthsBack = monthsBack,
            overallPeriod = overallPeriod,
            startDate = startDate,
            endDate = endDate
        )

        return when (spec.recipe) {
            PacketRecipe.MONDAY_SHEPHERD -> {
                val service = spec.latestWeeklyDay
                listOf(
                    report(ReportKind.SUNDAY_SERVICE, month = YearMonth.from(service), sunday = service),
                    report(ReportKind.FOLLOW_UP, month = YearMonth.from(service), sunday = service),
                    report(ReportKind.FIRST_TIMER_RETENTION, monthsBack = 3),
                    report(ReportKind.CARE_STATUS),
                    report(ReportKind.BIRTHDAY_CALENDAR)
                )
            }
            PacketRecipe.MONTHLY_BOARD -> listOf(
                report(ReportKind.MONTHLY_SUMMARY),
                report(ReportKind.TRENDS, monthsBack = 12),
                report(ReportKind.MEMBER_ATTENDANCE_SUMMARY, monthsBack = 12),
                report(ReportKind.ROSTER)
            )
            PacketRecipe.QUARTERLY_REVIEW -> {
                val quarterStart = quarterStart(today)
                listOf(
                    report(
                        ReportKind.OVERALL,
                        overallPeriod = OverallPeriod.CUSTOM,
                        startDate = quarterStart,
                        endDate = today
                    ),
                    report(ReportKind.FIRST_TIMER_RETENTION, monthsBack = 3),
                    report(ReportKind.MONTHLY_SUMMARY)
                )
            }
        }
    }

    /**
     * Titles of the recipe's reports for [spec]'s weekly day, used on the
     * packet screen before anything is generated. Matches the titles of the
     * documents [specs] produces.
     */
    fun sectionTitles(spec: ReportPacketSpec): List<String> =
        specs(spec).map { reportKindTitle(it.kind, spec.weeklyServiceDay) }

    /** First day of the calendar quarter containing [today] (Jan/Apr/Jul/Oct 1). */
    fun quarterStart(today: LocalDate): LocalDate =
        LocalDate.of(today.year, ((today.monthValue - 1) / 3) * 3 + 1, 1)

    /**
     * Period line under the packet title on the cover: what dates the recipe
     * covers for [spec]'s day, and the location scope.
     */
    fun coverSubtitle(spec: ReportPacketSpec, locationLabel: String?): String {
        val today = spec.today
        val month = YearMonth.from(today)
        val period = when (spec.recipe) {
            PacketRecipe.MONDAY_SHEPHERD ->
                "${DateUtils.dayName(spec.weeklyServiceDay)} service ${DateUtils.formatShort(spec.latestWeeklyDay)} · birthdays ${DateUtils.formatMonthYear(month)}"
            PacketRecipe.MONTHLY_BOARD -> "${DateUtils.formatMonthYear(month)} · 12-month view"
            PacketRecipe.QUARTERLY_REVIEW ->
                "Quarter to date · ${DateUtils.formatShort(quarterStart(today))} – ${DateUtils.formatShort(today)}"
        }
        val loc = locationLabel?.takeIf { it.isNotBlank() } ?: "Location"
        return "$period · Location: $loc"
    }

    /**
     * Lay [pageCounts] (one per report, in recipe order) after the cover and
     * contents. The contents page count follows from how many reports there
     * are, so a long recipe spills to a second contents page.
     */
    fun plan(recipeTitle: String, titles: List<String>, pageCounts: List<Int>): ReportPacketPlan {
        require(titles.size == pageCounts.size) { "titles and pageCounts must have the same size" }
        val tocPages = if (titles.isEmpty()) 1 else (titles.size - 1) / TOC_ROWS_PER_PAGE + 1
        var next = 2 + tocPages
        val sections = titles.mapIndexed { index, title ->
            val pages = pageCounts[index].coerceAtLeast(1)
            PacketSectionRef(title = title, startPage = next, pageCount = pages).also { next += pages }
        }
        return ReportPacketPlan(title = recipeTitle, sections = sections, tocPages = tocPages)
    }
}

/**
 * In-app nudge for the weekly packet. Nothing runs in the background: the app
 * only checks, on open, whether this week's packet has been suggested yet.
 * The suggestion appears once per week, after this week's service day has
 * passed (so on Monday for a Sunday service) and before the next one.
 */
object PacketNudge {

    /** ISO week key such as "2027-W01". */
    fun weekKey(today: LocalDate): String {
        val fields = WeekFields.ISO
        val week = today.get(fields.weekOfWeekBasedYear())
        return "${today.get(fields.weekBasedYear())}-W${week.toString().padStart(2, '0')}"
    }

    /**
     * True when this week's packet has not been suggested yet and the week's
     * service has already happened (today is after the latest weekly day).
     */
    fun shouldShow(today: LocalDate, weeklyServiceDay: DayOfWeek, lastShownWeek: String?): Boolean {
        if (lastShownWeek == weekKey(today)) return false
        val latest = today.with(TemporalAdjusters.previousOrSame(weeklyServiceDay))
        return today.isAfter(latest)
    }
}
