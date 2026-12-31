package ph.jiln.attendance.data

import org.json.JSONObject
import ph.jiln.attendance.report.OverallPeriod
import ph.jiln.attendance.report.ReportAudience
import ph.jiln.attendance.report.ReportFormat
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportSetupState
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.YearMonth

/** Encodes/decodes a ReportSetupState into the local report_presets table. */
object ReportPresetCodec {

    /** Stored-JSON version: 1 = the original Overall-only rows, 2 adds kind + schema. */
    const val SCHEMA = 2

    fun encode(state: ReportSetupState, kind: ReportKind = ReportKind.OVERALL): String {
        val o = JSONObject()
        o.put("schema", SCHEMA)
        o.put("kind", kind.name)
        o.put("month", state.month.toString())
        o.put("sunday", state.sunday?.toString() ?: JSONObject.NULL)
        o.put("monthsBack", state.monthsBack)
        o.put("absentThreshold", state.absentThreshold)
        o.put("includeArchived", state.includeArchived)
        o.put("profileFilter", state.profileFilter?.code ?: JSONObject.NULL)
        o.put("format", state.format.name)
        o.put("overallPeriod", state.overallPeriod.name)
        o.put("startDate", state.startDate?.toString() ?: JSONObject.NULL)
        o.put("endDate", state.endDate?.toString() ?: JSONObject.NULL)
        o.put("gatheringTypeUuids", state.gatheringTypeUuids?.joinToString(",") ?: JSONObject.NULL)
        o.put("includeGuests", state.includeGuests)
        o.put("includeGlossary", state.includeGlossary)
        o.put("audience", state.audience.name)
        return o.toString()
    }

    /** Which report page a preset belongs to. Rows saved before schema 2 were Overall presets. */
    fun kindOf(json: String): ReportKind {
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return ReportKind.OVERALL
        val name = o.optString("kind", "")
        return ReportKind.entries.firstOrNull { it.name == name } ?: ReportKind.OVERALL
    }

    fun decode(json: String): ReportSetupState {
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return ReportSetupState()
        fun date(key: String): LocalDate? = if (o.isNull(key)) null
        else runCatching { LocalDate.parse(o.optString(key)) }.getOrNull()
        fun set(key: String): Set<String>? {
            if (o.isNull(key)) return null
            val raw = o.optString(key).trim()
            return if (raw.isEmpty()) null else raw.split(',').toSet()
        }
        val period = runCatching { OverallPeriod.valueOf(o.optString("overallPeriod")) }
            .getOrDefault(OverallPeriod.MONTHLY)
        return ReportSetupState(
            // A relative period ("This month") always resolves against today,
            // so the month the preset was saved in is not carried over.
            month = if (period.isRelative) YearMonth.now()
            else runCatching { YearMonth.parse(o.optString("month")) }.getOrDefault(YearMonth.now()),
            sunday = date("sunday"),
            monthsBack = o.optInt("monthsBack", 6),
            absentThreshold = o.optInt("absentThreshold", 3),
            includeArchived = o.optBoolean("includeArchived", false),
            profileFilter = if (o.isNull("profileFilter")) null
            else Profile.entries.firstOrNull { it.code == o.optString("profileFilter") },
            format = runCatching { ReportFormat.valueOf(o.optString("format")) }.getOrDefault(ReportFormat.PDF),
            overallPeriod = period,
            startDate = date("startDate"),
            endDate = date("endDate"),
            gatheringTypeUuids = set("gatheringTypeUuids"),
            includeGuests = o.optBoolean("includeGuests", false),
            includeGlossary = o.optBoolean("includeGlossary", false),
            audience = runCatching { ReportAudience.valueOf(o.optString("audience")) }
                .getOrDefault(ReportAudience.INTERNAL)
        )
    }
}

/**
 * Which report pages offer saved presets (5.2.3). A preset remembers the
 * period and filters, so it is only worth offering where the page has filter
 * choices that combine in different ways: Overall (period, gathering types,
 * guests), Roster (profile, archived), Follow-up (absence threshold), Member
 * Attendance Summary (months, profile, guests) and Gathering & Service
 * Summary (month, types, guests). Single-period reports (Monthly Attendance
 * Summary, Sunday Service Report, Trends, First-Timer & Retention, Care
 * Status, Birthday Calendar, Data Quality, Annual Yearbook) only step a
 * month or year, and each page already remembers its filters between visits,
 * so they show no preset card. Presets saved earlier for a hidden report
 * stay in the table untouched and simply are not listed.
 */
object ReportPresets {
    private val SUPPORTED: Set<ReportKind> = setOf(
        ReportKind.OVERALL,
        ReportKind.ROSTER,
        ReportKind.FOLLOW_UP,
        ReportKind.MEMBER_ATTENDANCE_SUMMARY,
        ReportKind.GATHERING_SUMMARY
    )

    fun supports(kind: ReportKind): Boolean = kind in SUPPORTED
}

/**
 * Remembers each report page's last filters between visits. Only filters are
 * kept — dates always open on the current period, so a page that was last
 * used in an older month still starts on this month.
 */
object ReportFilterMemory {

    /** Keeps the filters but resets every date field to the current period. */
    fun withCurrentPeriod(
        state: ReportSetupState,
        today: LocalDate = LocalDate.now(),
        weeklyServiceDay: DayOfWeek = DayOfWeek.SUNDAY
    ): ReportSetupState {
        val month = YearMonth.from(today)
        return state.copy(
            month = month,
            sunday = DateUtils.defaultWeeklyDay(month, weeklyServiceDay, today),
            startDate = null,
            endDate = null,
            presetName = null
        )
    }

    fun encodeMap(states: Map<ReportKind, ReportSetupState>): String {
        val o = JSONObject()
        for ((kind, state) in states) o.put(kind.name, ReportPresetCodec.encode(state, kind))
        return o.toString()
    }

    fun decodeMap(json: String?): Map<ReportKind, ReportSetupState> {
        if (json.isNullOrBlank()) return emptyMap()
        val o = runCatching { JSONObject(json) }.getOrNull() ?: return emptyMap()
        val out = linkedMapOf<ReportKind, ReportSetupState>()
        for (kind in ReportKind.entries) {
            val raw = o.optString(kind.name, "")
            if (raw.isNotEmpty()) out[kind] = ReportPresetCodec.decode(raw)
        }
        return out
    }
}
