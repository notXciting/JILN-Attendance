package ph.jiln.attendance.report

import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Location
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

enum class ReportKind(
    val title: String,
    val description: String,
    val fileLabel: String
) {
    MONTHLY_SUMMARY(
        "Monthly Attendance Summary",
        "KPI tiles, a Sunday-by-Sunday table, per-profile breakdown and a chart for one month.",
        "Monthly_Summary"
    ),
    SUNDAY_SERVICE(
        "Sunday Service Report",
        "Totals for one Sunday: attendance rate, profile breakdown, first-timers and visitors, and the absentee list.",
        "Sunday"
    ),
    ROSTER(
        "Member Roster / Directory",
        "Printable directory grouped by profile with age, gender, phone and status.",
        "Roster"
    ),
    TRENDS(
        "Attendance Trends",
        "Last 6 or 12 months at a glance: average per Sunday, unique attendees, rate and trend chart.",
        "Trends"
    ),
    FOLLOW_UP(
        "Follow-up / Absentee Report",
        "Members absent for several recorded Sundays in a row, with phone numbers for pastoral follow-up.",
        "Follow_Up"
    ),
    OVERALL(
        "Overall Attendance Report",
        "Weekly, monthly, yearly, custom range or a relative period (this month, last month, this year), with gathering-type and guest filters.",
        "Overall"
    ),
    FIRST_TIMER_RETENTION(
        "First-Timer & Retention Report",
        "First-time visitors grouped by month with their return and conversion rates, and pending welcome follow-ups.",
        "First_Timer_Retention"
    ),
    MEMBER_ATTENDANCE_SUMMARY(
        "Member Attendance Summary",
        "Each person's attended, possible, rate, streak and last attended over 3, 6 or 12 months, with a profile filter.",
        "Member_Attendance_Summary"
    ),
    CARE_STATUS(
        "Care & Follow-up Status",
        "Open, snoozed and done follow-up tasks, the contact log summary and the oldest open tasks.",
        "Care_Status"
    ),
    BIRTHDAY_CALENDAR(
        "Birthday & Milestone Calendar",
        "Upcoming birthdays and membership anniversaries for the chosen month.",
        "Birthdays"
    ),
    DATA_QUALITY(
        "Data Quality Report",
        "Missing phone or birthdate, likely duplicates, frequent guests, active members without a QR card and unreviewed data issues.",
        "Data_Quality"
    ),
    GATHERING_SUMMARY(
        "Gathering & Service Summary",
        "Each gathering with type, time, present, guests, walk-ins, first-timers, rate and notes, filterable by type.",
        "Gathering_Summary"
    ),
    ANNUAL_YEARBOOK(
        "Annual Yearbook / Year in Review",
        "One year at a glance: monthly totals and growth, profile mix, top months and a retention story.",
        "Yearbook"
    )
}

/**
 * Title for a report kind. The weekly service report follows the configured
 * weekly service day ("Wednesday Service Report"); every other kind is fixed.
 */
fun reportKindTitle(kind: ReportKind, weeklyDay: DayOfWeek): String =
    if (kind == ReportKind.SUNDAY_SERVICE && weeklyDay != DayOfWeek.SUNDAY) {
        "${DateUtils.dayName(weeklyDay)} Service Report"
    } else {
        kind.title
    }

/**
 * Description for a report kind, following the configured weekly service day.
 * With the default Sunday it is the unchanged enum text.
 */
fun reportKindDescription(kind: ReportKind, weeklyDay: DayOfWeek): String {
    if (weeklyDay == DayOfWeek.SUNDAY) return kind.description
    val day = DateUtils.dayName(weeklyDay)
    return when (kind) {
        ReportKind.MONTHLY_SUMMARY ->
            "KPI tiles, a week-by-week table, per-profile breakdown and a chart for one month."
        ReportKind.SUNDAY_SERVICE ->
            "Totals for one $day: attendance rate, profile breakdown, first-timers and visitors, and the absentee list."
        ReportKind.TRENDS ->
            "Last 6 or 12 months at a glance: average per service, unique attendees, rate and trend chart."
        else -> kind.description
    }
}

enum class OverallPeriod(val label: String) {
    /** Relative periods follow today's date, so presets that use them stay current. */
    THIS_MONTH("This month"),
    LAST_MONTH("Last month"),
    THIS_YEAR("This year"),
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
    YEARLY("Yearly"),
    CUSTOM("Custom range");

    val isRelative: Boolean
        get() = this == THIS_MONTH || this == LAST_MONTH || this == THIS_YEAR
}

enum class ReportFormat(val label: String, val extension: String, val mimeType: String) {
    PDF("PDF", "pdf", "application/pdf"),
    CSV("CSV (Excel)", "csv", "text/csv"),
    XLSX("XLSX (Excel)", "xlsx", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet")
}

/**
 * Everything needed to build one report. [month]/[sunday] drive the period;
 * [asOf] stamps roster/follow-up reports. Pure data — safe to keep in the
 * navigation back stack.
 */
data class ReportSpec(
    val kind: ReportKind,
    val month: YearMonth = YearMonth.now(),
    val sunday: LocalDate? = null,
    /** Weekday of the weekly service; weekly rows and averages follow it. */
    val weeklyServiceDay: DayOfWeek = DayOfWeek.SUNDAY,
    val asOf: LocalDate = LocalDate.now(),
    val monthsBack: Int = 6,
    val absentThreshold: Int = 3,
    val includeArchived: Boolean = false,
    val profileFilter: Profile? = null,
    // Overall report filters
    val overallPeriod: OverallPeriod = OverallPeriod.MONTHLY,
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
    val gatheringTypeUuids: Set<String>? = null,
    val includeGuests: Boolean = false,
    /** When true, the PDF ends with a "What the numbers mean" glossary block. */
    val includeGlossary: Boolean = false,
    /**
     * Who the report is for. PUBLIC (a "Public copy") hides phone numbers,
     * birthdays, ages and private notes and labels the file `..._Public`.
     */
    val audience: ReportAudience = ReportAudience.INTERNAL,
    /**
     * Human-readable location scope shown in the report header/footer and
     * file name (this phone's location). Resolved by the repository; not
     * persisted in presets. Null falls back to "Location".
     */
    val locationLabel: String? = null
) {
    fun fileName(format: ReportFormat): String {
        val suffix = when (kind) {
            ReportKind.MONTHLY_SUMMARY ->
                DateUtils.formatFileMonth(month)
            ReportKind.SUNDAY_SERVICE ->
                (sunday ?: asOf).toString()
            ReportKind.ROSTER ->
                asOf.toString()
            ReportKind.TRENDS ->
                "${DateUtils.formatFileMonth(month.minusMonths((monthsBack - 1).toLong()))}_to_${DateUtils.formatFileMonth(month)}"
            ReportKind.FOLLOW_UP ->
                (sunday ?: asOf).toString()
            ReportKind.OVERALL -> {
                // The resolved range, so relative periods ("This month") and
                // custom ranges both name the dates the report actually covers.
                val (start, end) = OverallReportBuilder.effectiveRange(this)
                "${start}_to_${end}"
            }
            ReportKind.FIRST_TIMER_RETENTION, ReportKind.MEMBER_ATTENDANCE_SUMMARY ->
                "${DateUtils.formatFileMonth(month.minusMonths((monthsBack - 1).toLong()))}_to_${DateUtils.formatFileMonth(month)}"
            ReportKind.CARE_STATUS, ReportKind.DATA_QUALITY ->
                asOf.toString()
            ReportKind.BIRTHDAY_CALENDAR, ReportKind.GATHERING_SUMMARY ->
                DateUtils.formatFileMonth(month)
            ReportKind.ANNUAL_YEARBOOK ->
                month.year.toString()
        }
        val location = ReportLocationLabel.fileSafe(
            locationLabel ?: "Location"
        )
        val audienceTag = if (audience == ReportAudience.PUBLIC && PublicCopy.hidesDetails(kind)) "_Public" else ""
        return "JILN_Report_${kind.fileLabel}_${location}_$suffix$audienceTag.${format.extension}"
    }
}

/** Internal (everything) or Public copy (personal details hidden). */
enum class ReportAudience(val label: String) {
    INTERNAL("Internal"),
    PUBLIC("Public copy")
}

/**
 * Attendance 2.0 extras fed to the classic report builders: people excused on
 * a date (never present, never absent) and anonymous walk-ins counted at the
 * door. Empty defaults keep every pre-5.0 report exactly the same.
 */
data class ReportExtras(
    val excusedByDay: Map<Long, Set<String>> = emptyMap(),
    val walkInsByDay: Map<Long, Int> = emptyMap()
)

/** File-name-safe form of a report's location label. */
object ReportLocationLabel {

    /** "Sto. Domingo" -> "Sto_Domingo"; "Main Church, Topas Sogod" -> "Main_Church_Topas_Sogod". */
    fun fileSafe(label: String): String =
        label.trim().replace(Regex("[^A-Za-z0-9]+"), "_").trim('_').ifBlank { "Location" }
}

/**
 * Setup choices held in the navigation route so Back from a preview returns
 * to the exact same setup (month, Sunday, options, format).
 */
data class ReportSetupState(
    val month: YearMonth = YearMonth.now(),
    val sunday: LocalDate? = null,
    val monthsBack: Int = 6,
    val absentThreshold: Int = 3,
    val includeArchived: Boolean = false,
    val profileFilter: Profile? = null,
    val format: ReportFormat = ReportFormat.PDF,
    val overallPeriod: OverallPeriod = OverallPeriod.MONTHLY,
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
    val gatheringTypeUuids: Set<String>? = null,
    val includeGuests: Boolean = false,
    val includeGlossary: Boolean = false,
    val audience: ReportAudience = ReportAudience.INTERNAL,
    val presetName: String? = null
) {
    /**
     * Weekly service date in effect for [month]: the picked one when it falls
     * in the month on [day], else that month's default for [day].
     */
    fun effectiveWeeklyDay(day: DayOfWeek = DayOfWeek.SUNDAY): LocalDate? =
        sunday?.takeIf { YearMonth.from(it) == month && it.dayOfWeek == day }
            ?: DateUtils.defaultWeeklyDay(month, day)
}

enum class CellAlign { LEFT, CENTER, RIGHT }

data class Kpi(val label: String, val value: String)

/** Plain-language explanation of one label/column shown in a report. */
data class GlossaryEntry(val term: String, val meaning: String)

sealed interface ReportSection

data class KpiSection(val items: List<Kpi>) : ReportSection

data class ParagraphSection(val text: String) : ReportSection

data class TableSection(
    val title: String? = null,
    val headers: List<String>,
    val rows: List<List<String>>,
    val columnWeights: List<Float>? = null,
    val aligns: List<CellAlign>? = null
) : ReportSection

data class ChartSection(
    val title: String,
    val labels: List<String>,
    val values: List<Double>
) : ReportSection

/** Renderer-neutral report: painter (PDF/preview) and CSV both read this. */
data class ReportDocument(
    val kind: ReportKind,
    val title: String,
    val subtitle: String,
    val generatedAtMillis: Long,
    val sections: List<ReportSection>,
    val footnotes: List<String> = emptyList(),
    /** Term-by-term explanations; shown in the preview "?" dialog and,
     *  when [includeGlossary] is true, printed at the end of the PDF. */
    val glossary: List<GlossaryEntry> = emptyList(),
    val includeGlossary: Boolean = false,
    /** Location scope shown in the footer, e.g. "Topas Sogod" or "All Locations". */
    val locationLabel: String? = null
) {
    /** First table — the one exported as CSV. */
    fun mainTable(): TableSection? =
        sections.filterIsInstance<TableSection>().firstOrNull()
}

/**
 * Validation problem for a report setup, or null when the setup can run.
 * Only a custom Overall range can be invalid today (an end before its start).
 */
fun reportSetupIssue(kind: ReportKind, state: ReportSetupState): String? {
    if (kind != ReportKind.OVERALL || state.overallPeriod != OverallPeriod.CUSTOM) return null
    val start = state.startDate
    val end = state.endDate
    return if (start != null && end != null && end.isBefore(start)) {
        "The end date is before the start date. Pick an end date on or after ${DateUtils.formatShort(start)}."
    } else null
}

/**
 * One-line live summary of what the current setup covers, shown above the
 * Preview / Export footer on the report setup page.
 */
fun reportSetupSummary(
    kind: ReportKind,
    state: ReportSetupState,
    weeklyDay: DayOfWeek = DayOfWeek.SUNDAY
): String {
    val month = state.month
    val months = "${state.monthsBack} month${if (state.monthsBack == 1) "" else "s"}"
    val profile = state.profileFilter?.let { "${it.code} — ${it.title}" } ?: "All profiles"
    val guestText = if (state.includeGuests) "guests included" else "members only"
    val base = when (kind) {
        ReportKind.MONTHLY_SUMMARY -> DateUtils.formatMonthYear(month)
        ReportKind.SUNDAY_SERVICE -> {
            val day = state.effectiveWeeklyDay(weeklyDay)
                ?: DateUtils.defaultWeeklyDay(month, weeklyDay) ?: month.atDay(1)
            "${DateUtils.dayName(weeklyDay)} service · ${DateUtils.formatShort(day)}"
        }
        ReportKind.TRENDS -> "Last $months ending ${DateUtils.formatMonthYear(month)}"
        ReportKind.ROSTER -> buildString {
            append(profile)
            append(if (state.includeArchived) " · archived included" else " · archived hidden")
            append(" · as of today")
        }
        ReportKind.FOLLOW_UP ->
            "Absent ${state.absentThreshold}+ ${DateUtils.dayNamePlural(weeklyDay)} in a row · as of today"
        ReportKind.OVERALL -> {
            val spec = ReportSpec(
                kind = kind, month = month, sunday = state.effectiveWeeklyDay(weeklyDay),
                weeklyServiceDay = weeklyDay, overallPeriod = state.overallPeriod,
                startDate = state.startDate, endDate = state.endDate
            )
            val (from, to) = OverallReportBuilder.effectiveRange(spec)
            val typeCount = state.gatheringTypeUuids?.size ?: 0
            buildString {
                append(state.overallPeriod.label)
                append(" · ${DateUtils.formatShort(from)} – ${DateUtils.formatShort(to)}")
                append(if (typeCount == 0) " · all types" else " · $typeCount type${if (typeCount == 1) "" else "s"}")
                append(" · $guestText")
            }
        }
        ReportKind.FIRST_TIMER_RETENTION -> "First visits in the last $months ending ${DateUtils.formatMonthYear(month)}"
        ReportKind.MEMBER_ATTENDANCE_SUMMARY ->
            "Last $months ending ${DateUtils.formatMonthYear(month)} · $profile · $guestText"
        ReportKind.CARE_STATUS -> "All follow-up tasks and contact log · as of today"
        ReportKind.BIRTHDAY_CALENDAR -> DateUtils.formatMonthYear(month)
        ReportKind.DATA_QUALITY -> "Record checks · as of today"
        ReportKind.GATHERING_SUMMARY -> {
            val typeCount = state.gatheringTypeUuids?.size ?: 0
            DateUtils.formatMonthYear(month) +
                (if (typeCount == 0) " · all gathering types"
                else " · $typeCount gathering type${if (typeCount == 1) "" else "s"}")
        }
        ReportKind.ANNUAL_YEARBOOK -> "Year ${month.year}"
    }
    return if (state.audience == ReportAudience.PUBLIC && PublicCopy.hidesDetails(kind)) {
        "$base · Public copy"
    } else base
}
