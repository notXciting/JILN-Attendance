package ph.jiln.attendance.report

import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Profile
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
    )
}

enum class ReportFormat(val label: String, val extension: String, val mimeType: String) {
    PDF("PDF", "pdf", "application/pdf"),
    CSV("CSV (Excel)", "csv", "text/csv")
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
    val asOf: LocalDate = LocalDate.now(),
    val monthsBack: Int = 6,
    val absentThreshold: Int = 3,
    val includeArchived: Boolean = false,
    val profileFilter: Profile? = null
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
        }
        return "JILN_Report_${kind.fileLabel}_$suffix.${format.extension}"
    }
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
    val format: ReportFormat = ReportFormat.PDF
) {
    /** Sunday in effect for [month]: the picked one, else that month's default. */
    val effectiveSunday: LocalDate?
        get() = sunday?.takeIf { YearMonth.from(it) == month } ?: DateUtils.defaultSunday(month)
}

enum class CellAlign { LEFT, CENTER, RIGHT }

data class Kpi(val label: String, val value: String)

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
    val footnotes: List<String> = emptyList()
) {
    /** First table — the one exported as CSV. */
    fun mainTable(): TableSection? =
        sections.filterIsInstance<TableSection>().firstOrNull()
}
