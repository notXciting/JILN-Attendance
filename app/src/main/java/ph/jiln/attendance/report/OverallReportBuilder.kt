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
        generatedAtMillis: Long = System.currentTimeMillis()
    ): ReportDocument {
        val (start, end) = effectiveRange(spec)
        val locationByUuid = locations.associateBy { it.uuid }
        val typeByUuid = types.associateBy { it.uuid }
        val personByUuid = people.filter { it.deletedAt == null }.associateBy { it.uuid }
        val gatheringByUuid = gatherings.filter { it.deletedAt == null }.associateBy { it.uuid }

        val allowedLocations = spec.locationUuids?.takeIf { it.isNotEmpty() }
        val allowedTypes = spec.gatheringTypeUuids?.takeIf { it.isNotEmpty() }

        val filteredGatherings = gatheringByUuid.values.filter { g ->
            val date = DateUtils.fromEpochDay(g.dateEpochDay)
            !date.isBefore(start) && !date.isAfter(end) &&
                (allowedLocations == null || g.locationUuid in allowedLocations) &&
                (allowedTypes == null || g.typeUuid in allowedTypes)
        }
        val allowedGatheringIds = filteredGatherings.map { it.uuid }.toSet()

        val marks = attendance.filter { a ->
            a.deletedAt == null &&
                a.gatheringUuid in allowedGatheringIds &&
                (spec.includeServing || !a.isServing)
        }.mapNotNull { a ->
            val person = personByUuid[a.personUuid] ?: return@mapNotNull null
            if (!spec.includeGuests && person.isGuest) return@mapNotNull null
            val gathering = gatheringByUuid[a.gatheringUuid] ?: return@mapNotNull null
            AttendanceMark(a, gathering, person)
        }

        val uniquePeople = marks.map { it.attendance.personUuid }.toSet().size
        val totalAttendance = marks.size
        val servingMarks = marks.count { it.attendance.isServing }

        data class Bucket(val label: String, val start: LocalDate)

        fun bucketKey(date: LocalDate): Bucket = when (spec.overallPeriod) {
            OverallPeriod.WEEKLY -> {
                val weekStart = date.minusDays(((date.dayOfWeek.value + 6) % 7).toLong())
                Bucket("Week of ${DateUtils.formatShort(weekStart)}", weekStart)
            }
            OverallPeriod.MONTHLY, OverallPeriod.YEARLY -> {
                val ym = YearMonth.from(date)
                val label = if (spec.overallPeriod == OverallPeriod.YEARLY) {
                    ym.format(DateTimeFormatter.ofPattern("MMM yyyy"))
                } else {
                    DateUtils.formatMonthYear(ym)
                }
                Bucket(label, ym.atDay(1))
            }
            OverallPeriod.CUSTOM -> Bucket(DateUtils.formatShort(date), date)
        }

        val buckets = TreeMap<String, MutableList<AttendanceMark>>()
        marks.forEach { mark ->
            val key = bucketKey(DateUtils.fromEpochDay(mark.gathering.dateEpochDay))
            buckets.getOrPut(key.label) { mutableListOf() }.add(mark)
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

        val locationLabel = spec.locationLabel ?: ReportLocationLabel.forSpec(spec, locations)
        val filterParts = buildList {
            add(
                when {
                    allowedLocations == null -> "Locations: All"
                    locationLabel.contains(",") -> "Locations: $locationLabel"
                    else -> "Location: $locationLabel"
                }
            )
            add(if (allowedTypes == null) "All gathering types" else allowedTypes.mapNotNull { typeByUuid[it]?.name }.sorted().joinToString(", "))
            add(if (spec.includeGuests) "Guests included" else "Members only")
            add(if (spec.includeServing) "Serving included" else "Serving excluded")
        }.joinToString(" · ")

        val sections = buildList {
            add(
                KpiSection(
                    listOf(
                        Kpi("Total attendance", totalAttendance.toString()),
                        Kpi("Unique people", uniquePeople.toString()),
                        Kpi("Gatherings", filteredGatherings.size.toString()),
                        Kpi("Serving marks", servingMarks.toString()),
                        Kpi("Period", "${DateUtils.formatShort(start)} – ${DateUtils.formatShort(end)}"),
                        Kpi("Average per gathering", if (filteredGatherings.isEmpty()) "0.0" else "%.1f".format(totalAttendance.toDouble() / filteredGatherings.size))
                    )
                )
            )
            add(
                ParagraphSection(
                    subtitleText(spec, locationByUuid, typeByUuid, allowedLocations, allowedTypes)
                )
            )
            if (orderedBuckets.isNotEmpty()) {
                add(
                    TableSection(
                        title = "By ${spec.overallPeriod.label.lowercase()}",
                        headers = listOf("Period", "Attendance", "Unique people", "Serving"),
                        rows = orderedBuckets.map { (label, rows) ->
                            listOf(
                                label,
                                rows.size.toString(),
                                rows.map { it.attendance.personUuid }.toSet().size.toString(),
                                rows.count { it.attendance.isServing }.toString()
                            )
                        },
                        columnWeights = listOf(2f, 1f, 1f, 0.9f),
                        aligns = listOf(CellAlign.LEFT, CellAlign.CENTER, CellAlign.CENTER, CellAlign.CENTER)
                    )
                )
                add(
                    ChartSection(
                        title = "Attendance by ${spec.overallPeriod.label.lowercase()}",
                        labels = orderedBuckets.map { it.key.take(14) },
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
            footnotes = listOf(
                "Total attendance counts attendance marks; unique people counts distinct people in the selected range.",
                if (spec.includeServing) "Serving team marks are included in total attendance." else "Serving team marks are excluded from headcount by default.",
                if (spec.includeGuests) "Guests are included in total attendance and unique people." else "Guests are excluded; enable Guests included to count them."
            ),
            glossary = ReportBuilder.overallGlossary(spec),
            includeGlossary = spec.includeGlossary,
            locationLabel = locationLabel
        )
    }

    private data class AttendanceMark(
        val attendance: AttendanceRecord,
        val gathering: Gathering,
        val person: Person
    )

    fun effectiveRange(spec: ReportSpec): Pair<LocalDate, LocalDate> {
        spec.startDate?.let { start ->
            spec.endDate?.let { end -> if (!end.isBefore(start)) return start to end }
        }
        return when (spec.overallPeriod) {
            OverallPeriod.WEEKLY -> {
                val base = spec.sunday ?: spec.asOf
                val start = base.minusDays((base.dayOfWeek.value % 7).toLong())
                start to start.plusDays(6)
            }
            OverallPeriod.MONTHLY -> spec.month.atDay(1) to spec.month.atEndOfMonth()
            OverallPeriod.YEARLY -> LocalDate.of(spec.month.year, 1, 1) to LocalDate.of(spec.month.year, 12, 31)
            OverallPeriod.CUSTOM -> spec.month.atDay(1) to spec.month.atEndOfMonth()
        }
    }

    private fun subtitleText(
        spec: ReportSpec,
        locationByUuid: Map<String, Location>,
        typeByUuid: Map<String, GatheringType>,
        allowedLocations: Set<String>?,
        allowedTypes: Set<String>?
    ): String = buildString {
        append("Period: ${spec.overallPeriod.label}. ")
        append("Locations: ")
        append(allowedLocations?.mapNotNull { locationByUuid[it]?.name }?.sorted()?.joinToString(", ") ?: "All")
        append(". Types: ")
        append(allowedTypes?.mapNotNull { typeByUuid[it]?.name }?.sorted()?.joinToString(", ") ?: "All")
        append(". ")
        append(if (spec.includeGuests) "Guests included" else "Guests excluded")
        append(", ")
        append(if (spec.includeServing) "serving included." else "serving excluded.")
    }
}
