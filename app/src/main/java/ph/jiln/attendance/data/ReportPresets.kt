package ph.jiln.attendance.data

import org.json.JSONObject
import ph.jiln.attendance.report.OverallPeriod
import ph.jiln.attendance.report.ReportFormat
import ph.jiln.attendance.report.ReportSetupState
import java.time.LocalDate
import java.time.YearMonth

/** Encodes/decodes a ReportSetupState into the local report_presets table. */
object ReportPresetCodec {

    fun encode(state: ReportSetupState): String {
        val o = JSONObject()
        o.put("month", state.month.toString())
        o.put("sunday", state.sunday?.toString() ?: JSONObject.NULL)
        o.put("monthsBack", state.monthsBack)
        o.put("absentThreshold", state.absentThreshold)
        o.put("includeArchived", state.includeArchived)
        o.put("profileFilter", state.profileFilter?.code ?: JSONObject.NULL)
        o.put("format", state.format.name)
        o.put("locationUuid", state.locationUuid ?: JSONObject.NULL)
        o.put("overallPeriod", state.overallPeriod.name)
        o.put("startDate", state.startDate?.toString() ?: JSONObject.NULL)
        o.put("endDate", state.endDate?.toString() ?: JSONObject.NULL)
        o.put("locationUuids", state.locationUuids?.joinToString(",") ?: JSONObject.NULL)
        o.put("gatheringTypeUuids", state.gatheringTypeUuids?.joinToString(",") ?: JSONObject.NULL)
        o.put("includeGuests", state.includeGuests)
        o.put("includeServing", state.includeServing)
        o.put("includeGlossary", state.includeGlossary)
        return o.toString()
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
        return ReportSetupState(
            month = runCatching { YearMonth.parse(o.optString("month")) }.getOrDefault(YearMonth.now()),
            sunday = date("sunday"),
            monthsBack = o.optInt("monthsBack", 6),
            absentThreshold = o.optInt("absentThreshold", 3),
            includeArchived = o.optBoolean("includeArchived", false),
            profileFilter = if (o.isNull("profileFilter")) null
            else Profile.entries.firstOrNull { it.code == o.optString("profileFilter") },
            format = runCatching { ReportFormat.valueOf(o.optString("format")) }.getOrDefault(ReportFormat.PDF),
            locationUuid = if (o.isNull("locationUuid")) null else o.optString("locationUuid").ifBlank { null },
            overallPeriod = runCatching { OverallPeriod.valueOf(o.optString("overallPeriod")) }
                .getOrDefault(OverallPeriod.MONTHLY),
            startDate = date("startDate"),
            endDate = date("endDate"),
            locationUuids = set("locationUuids"),
            gatheringTypeUuids = set("gatheringTypeUuids"),
            includeGuests = o.optBoolean("includeGuests", false),
            includeServing = o.optBoolean("includeServing", false),
            includeGlossary = o.optBoolean("includeGlossary", false)
        )
    }
}
