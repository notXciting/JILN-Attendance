package ph.jiln.attendance.report

import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Location
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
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
        "Weekly, monthly, yearly or custom range with filters for locations, gathering types, guests and serving team.",
        "Overall"
    )
}

enum class OverallPeriod(val label: String) {
    WEEKLY("Weekly"),
    MONTHLY("Monthly"),
    YEARLY("Yearly"),
    CUSTOM("Custom range")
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
    val profileFilter: Profile? = null,
    // Phase 5/6 scope + overall report filters
    val locationUuid: String? = null,
    val overallPeriod: OverallPeriod = OverallPeriod.MONTHLY,
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
    val locationUuids: Set<String>? = null,
    val gatheringTypeUuids: Set<String>? = null,
    val includeGuests: Boolean = false,
    val includeServing: Boolean = false,
    /** When true, the PDF ends with a "What the numbers mean" glossary block. */
    val includeGlossary: Boolean = false,
    /**
     * Human-readable location scope shown in the report header/footer and
     * file name (e.g. "Topas Sogod", "All Locations"). Derived from
     * [locationUuid]/[locationUuids] via [ReportLocationLabel]; not
     * persisted in presets. Null falls back to the default scope.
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
                val start = startDate ?: month.atDay(1)
                val end = endDate ?: month.atEndOfMonth()
                "${start}_to_${end}"
            }
        }
        val location = ReportLocationLabel.fileSafe(
            locationLabel ?: ReportLocationLabel.defaultLabel(kind)
        )
        return "JILN_Report_${kind.fileLabel}_${location}_$suffix.${format.extension}"
    }
}

/**
 * Resolves the human-readable location scope of a report from its UUID
 * filters, and the file-name-safe form of that label. Pure logic so the
 * setup screen, repository, and builders all agree.
 */
object ReportLocationLabel {

    /** Default scope words used when no explicit label was resolved. */
    fun defaultLabel(kind: ReportKind): String =
        if (kind == ReportKind.OVERALL) "All Locations" else "Main Church"

    /**
     * Label for [spec] given the known [locations] (in display order).
     * Single-location reports use [ReportSpec.locationUuid] (Main Church
     * when unset, matching the data layer); Overall uses
     * [ReportSpec.locationUuids], or "All Locations" when unset/empty.
     */
    fun forSpec(spec: ReportSpec, locations: List<Location>): String {
        val byUuid = locations.associateBy { it.uuid }
        return if (spec.kind == ReportKind.OVERALL) {
            val selected = spec.locationUuids?.takeIf { it.isNotEmpty() }
            if (selected == null) {
                "All Locations"
            } else {
                // Keep the locations' display order, not set iteration order.
                val names = locations.filter { it.uuid in selected }.map { it.name }
                names.ifEmpty { selected.mapNotNull { byUuid[it]?.name } }
                    .ifEmpty { listOf("All Locations") }
                    .joinToString(", ")
            }
        } else {
            spec.locationUuid?.let { byUuid[it]?.name }
                ?: byUuid[SyncIds.mainChurchUuid]?.name
                ?: "Main Church"
        }
    }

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
    val locationUuid: String? = null,
    val overallPeriod: OverallPeriod = OverallPeriod.MONTHLY,
    val startDate: LocalDate? = null,
    val endDate: LocalDate? = null,
    val locationUuids: Set<String>? = null,
    val gatheringTypeUuids: Set<String>? = null,
    val includeGuests: Boolean = false,
    val includeServing: Boolean = false,
    val includeGlossary: Boolean = false,
    val presetName: String? = null
) {
    /** Sunday in effect for [month]: the picked one, else that month's default. */
    val effectiveSunday: LocalDate?
        get() = sunday?.takeIf { YearMonth.from(it) == month } ?: DateUtils.defaultSunday(month)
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
