package ph.jiln.attendance.report

import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.GatheringType
import ph.jiln.attendance.data.Location
import ph.jiln.attendance.data.Person
import java.time.LocalDate
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.util.TreeMap
import kotlin.math.roundToInt

/** Pure builder for the Phase 6 Overall Attendance Report. */
object OverallReportBuilder {

    fun build(
        spec: ReportSpec,
        people: List<Person>,
        gatherings: List<Gathering>,
        locations: List<Location>,
        types: List<GatheringType>,
        attendance: List<AttendanceRecord>,
        generatedAtMillis: Long = System.currentTimeMillis(),
        includeRemoved: Boolean = false
    ): ReportDocument {
        val (start, end) = effectiveRange(spec)
        val locationByUuid = locations.associateBy { it.uuid }
        val typeByUuid = types.associateBy { it.uuid }
        // 5.0 history-safe: with [includeRemoved] people who were later removed
        // (Trash) keep the attendance they had while members; merged aliases are
        // never counted twice.
        val personByUuid = people
            .filter { it.mergedIntoUuid == null && (includeRemoved || it.deletedAt == null) }
            .associateBy { it.uuid }
        val gatheringByUuid = gatherings.filter { it.deletedAt == null }.associateBy { it.uuid }

        val allowedTypes = spec.gatheringTypeUuids?.takeIf { it.isNotEmpty() }

        val filteredGatherings = gatheringByUuid.values.filter { g ->
            val date = DateUtils.fromEpochDay(g.dateEpochDay)
            !date.isBefore(start) && !date.isAfter(end) &&
                (allowedTypes == null || g.typeUuid in allowedTypes)
        }
        val allowedGatheringIds = filteredGatherings.map { it.uuid }.toSet()

        val marks = attendance.filter { a ->
            a.isPresent &&
                a.gatheringUuid in allowedGatheringIds
        }.mapNotNull { a ->
            val person = personByUuid[a.personUuid] ?: return@mapNotNull null
            if (!spec.includeGuests && person.isGuest) return@mapNotNull null
            val gathering = gatheringByUuid[a.gatheringUuid] ?: return@mapNotNull null
            AttendanceMark(a, gathering, person)
        }

        val uniquePeople = marks.map { it.attendance.personUuid }.toSet().size
        val removedMarks = marks.filter { it.person.deletedAt != null }
        val removedIncluded = removedMarks.filter { !it.person.isGuest }.map { it.person.uuid }.distinct().size
        val removedGuestsIncluded = removedMarks.filter { it.person.isGuest }.map { it.person.uuid }.distinct().size
        val totalAttendance = marks.size
        // Only gatherings with attendance recorded count toward the totals and
        // the average; a gathering nobody was marked at is not counted.
        val recordedGatheringUuids = marks.map { it.gathering.uuid }.toSet()
        val recordedGatherings = recordedGatheringUuids.size

        // Walk-ins come from the same gatherings the other KPIs count; a
        // gathering with no person marks is not counted here either.
        val walkInTotal = recordedGatheringUuids.sumOf { gatheringByUuid[it]?.walkInCount?.coerceAtLeast(0) ?: 0 }

        val shortDay = DateTimeFormatter.ofPattern("MMM d")
        data class Bucket(val label: String, val start: LocalDate, val chartLabel: String)

        fun bucketKey(date: LocalDate): Bucket = when (spec.overallPeriod) {
            OverallPeriod.WEEKLY, OverallPeriod.THIS_MONTH, OverallPeriod.LAST_MONTH -> {
                val weekStart = date.minusDays(((date.dayOfWeek.value + 6) % 7).toLong())
                Bucket("Week of ${DateUtils.formatShort(weekStart)}", weekStart, weekStart.format(shortDay))
            }
            OverallPeriod.MONTHLY, OverallPeriod.YEARLY, OverallPeriod.THIS_YEAR -> {
                val ym = YearMonth.from(date)
                val monthlyNames = spec.overallPeriod == OverallPeriod.YEARLY ||
                    spec.overallPeriod == OverallPeriod.THIS_YEAR
                val label = if (monthlyNames) {
                    ym.format(DateTimeFormatter.ofPattern("MMM yyyy"))
                } else {
                    DateUtils.formatMonthYear(ym)
                }
                Bucket(label, ym.atDay(1), label)
            }
            OverallPeriod.CUSTOM -> {
                val short = DateUtils.formatShort(date)
                Bucket(short, date, date.format(shortDay))
            }
        }

        // Ordered by the bucket's real start date, not by its label text, so
        // monthly, weekly and daily rows stay chronological.
        val buckets = TreeMap<Bucket, MutableList<AttendanceMark>>(compareBy { it.start })
        marks.forEach { mark ->
            val key = bucketKey(DateUtils.fromEpochDay(mark.gathering.dateEpochDay))
            buckets.getOrPut(key) { mutableListOf() }.add(mark)
        }
        val orderedBuckets = buckets.entries.toList()

        val locationRows = (marks.groupBy { it.gathering.locationUuid }).entries
            .sortedBy { locationByUuid[it.key]?.sortOrder ?: Int.MAX_VALUE }
            .map { (locUuid, rows) ->
                listOf(
                    locationByUuid[locUuid]?.name ?: "Unknown location",
                    rows.map { it.gathering.uuid }.toSet().size.toString(),
                    rows.size.toString(),
                    rows.map { it.attendance.personUuid }.toSet().size.toString()
                )
            }

        val typeRows = marks.groupBy { it.gathering.typeUuid }.entries
            .sortedBy { typeByUuid[it.key]?.sortOrder ?: Int.MAX_VALUE }
            .map { (typeUuid, rows) ->
                listOf(
                    typeByUuid[typeUuid]?.name ?: "Unknown type",
                    rows.map { it.gathering.uuid }.toSet().size.toString(),
                    rows.size.toString(),
                    rows.map { it.attendance.personUuid }.toSet().size.toString()
                )
            }

        val locationLabel = spec.locationLabel ?: locations.firstOrNull()?.name ?: "Location"
        val filterParts = buildList {
            add("Location: $locationLabel")
            add(if (allowedTypes == null) "All gathering types" else allowedTypes.mapNotNull { typeByUuid[it]?.name }.sorted().joinToString(", "))
            add(if (spec.includeGuests) "Guests included" else "Members only")
        }.joinToString(" · ")

        val kpis = buildList {
            add(Kpi("Total attendance", totalAttendance.toString()))
            add(Kpi("Unique people", uniquePeople.toString()))
            add(Kpi("Gatherings", recordedGatherings.toString()))
            add(Kpi("Period", "${DateUtils.formatShort(start)} – ${DateUtils.formatShort(end)}"))
            add(Kpi("Average per gathering", if (recordedGatherings == 0) "0.0" else "%.1f".format(totalAttendance.toDouble() / recordedGatherings)))
            if (walkInTotal > 0) add(Kpi("Walk-ins", walkInTotal.toString()))
        }
        val sections = buildList {
            add(KpiSection(kpis))
            add(
                ParagraphSection(
                    subtitleText(spec, locationByUuid, typeByUuid, allowedTypes)
                )
            )
            if (orderedBuckets.isNotEmpty()) {
                add(
                    TableSection(
                        title = "By ${periodNoun(spec.overallPeriod)}",
                        headers = listOf("Period", "Attendance", "Unique people"),
                        rows = orderedBuckets.map { (bucket, rows) ->
                            listOf(
                                bucket.label,
                                rows.size.toString(),
                                rows.map { it.attendance.personUuid }.toSet().size.toString()
                            )
                        },
                        columnWeights = listOf(2f, 1f, 1f),
                        aligns = listOf(CellAlign.LEFT, CellAlign.CENTER, CellAlign.CENTER)
                    )
                )
                add(
                    ChartSection(
                        title = "Attendance by ${periodNoun(spec.overallPeriod)}",
                        labels = orderedBuckets.map { it.key.chartLabel },
                        values = orderedBuckets.map { it.value.size.toDouble() }
                    )
                )
            }
            if (locationRows.isNotEmpty()) {
                add(
                    TableSection(
                        title = "By location",
                        headers = listOf("Location", "Gatherings", "Attendance", "Unique people"),
                        rows = locationRows,
                        columnWeights = listOf(2.2f, 1f, 1f, 1f),
                        aligns = listOf(CellAlign.LEFT, CellAlign.CENTER, CellAlign.CENTER, CellAlign.CENTER)
                    )
                )
            }
            if (typeRows.isNotEmpty()) {
                add(
                    TableSection(
                        title = "By gathering type",
                        headers = listOf("Type", "Gatherings", "Attendance", "Unique people"),
                        rows = typeRows,
                        columnWeights = listOf(2.2f, 1f, 1f, 1f),
                        aligns = listOf(CellAlign.LEFT, CellAlign.CENTER, CellAlign.CENTER, CellAlign.CENTER)
                    )
                )
            }
            if (marks.isEmpty()) add(ParagraphSection("No attendance marks match these filters and period."))
        }

        return ReportDocument(
            kind = ReportKind.OVERALL,
            title = ReportKind.OVERALL.title,
            subtitle = "${DateUtils.formatShort(start)} – ${DateUtils.formatShort(end)} · $filterParts",
            generatedAtMillis = generatedAtMillis,
            sections = sections,
            footnotes = buildList {
                if (removedIncluded > 0) add(ReportBuilder.removedMembersNote(removedIncluded))
                if (removedGuestsIncluded > 0) add(ReportBuilder.removedGuestsNote(removedGuestsIncluded))
            },
            glossary = ReportBuilder.overallGlossary(spec) + buildList {
                if (walkInTotal > 0) add(
                    GlossaryEntry("Walk-ins", "Anonymous visitors and children counted at the door without a person record. Not included in Total attendance or Unique people.")
                )
                if (removedIncluded + removedGuestsIncluded > 0) add(
                    GlossaryEntry("Removed members", "Members and guests deleted from the directory (moved to Trash) are kept in history: the times they were marked present before removal still count in totals, unique people and the average per gathering.")
                )
            },
            includeGlossary = spec.includeGlossary,
            locationLabel = locationLabel
        )
    }

    /** Bucket noun for table and chart titles: "By month", "By week", "By year", "By date". */
    private fun periodNoun(period: OverallPeriod): String = when (period) {
        OverallPeriod.WEEKLY, OverallPeriod.THIS_MONTH, OverallPeriod.LAST_MONTH -> "week"
        OverallPeriod.MONTHLY, OverallPeriod.YEARLY, OverallPeriod.THIS_YEAR -> "month"
        OverallPeriod.CUSTOM -> "date"
    }

    private data class AttendanceMark(
        val attendance: AttendanceRecord,
        val gathering: Gathering,
        val person: Person
    )

    fun effectiveRange(spec: ReportSpec): Pair<LocalDate, LocalDate> {
        val today = spec.asOf
        return when (spec.overallPeriod) {
            OverallPeriod.WEEKLY -> {
                val base = spec.sunday ?: today
                val start = base.minusDays((base.dayOfWeek.value % 7).toLong())
                start to start.plusDays(6)
            }
            OverallPeriod.MONTHLY -> spec.month.atDay(1) to spec.month.atEndOfMonth()
            OverallPeriod.YEARLY -> LocalDate.of(spec.month.year, 1, 1) to LocalDate.of(spec.month.year, 12, 31)
            OverallPeriod.THIS_MONTH -> {
                val ym = YearMonth.from(today)
                ym.atDay(1) to ym.atEndOfMonth()
            }
            OverallPeriod.LAST_MONTH -> {
                val ym = YearMonth.from(today).minusMonths(1)
                ym.atDay(1) to ym.atEndOfMonth()
            }
            OverallPeriod.THIS_YEAR -> LocalDate.of(today.year, 1, 1) to LocalDate.of(today.year, 12, 31)
            OverallPeriod.CUSTOM -> {
                // Only a custom range uses the picked start/end dates.
                val start = spec.startDate
                val end = spec.endDate
                if (start != null && end != null && !end.isBefore(start)) start to end
                else spec.month.atDay(1) to spec.month.atEndOfMonth()
            }
        }
    }

    private fun subtitleText(
        spec: ReportSpec,
        locationByUuid: Map<String, Location>,
        typeByUuid: Map<String, GatheringType>,
        allowedTypes: Set<String>?
    ): String = buildString {
        append("Period: ${spec.overallPeriod.label}. ")
        append("Location: ")
        append(spec.locationLabel ?: locationByUuid.values.firstOrNull()?.name ?: "Location")
        append(". Types: ")
        append(allowedTypes?.mapNotNull { typeByUuid[it]?.name }?.sorted()?.joinToString(", ") ?: "All")
        append(". ")
        append(if (spec.includeGuests) "Guests included" else "Guests excluded")
    }
}
