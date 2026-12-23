package ph.jiln.attendance.report

import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.LegacyAttendance
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import kotlin.math.roundToInt

/**
 * Computes report documents from members + attendance. Pure JVM logic
 * (no Android types) so every number is unit-testable.
 *
 * Definitions used consistently across reports:
 * - A member is *active on* a date when not archived before that day and either
 *   created on/before that day, or already has an attendance record on/before
 *   that day (restores can carry attendance from before `createdAt`).
 * - *Location scope*: a report for a location counts only non-guest members
 *   whose home location is that location. A member with no home location
 *   counts under Main Church. Guests are never in the member scope.
 * - On a date a scoped member is exactly one of: *Present* (marked here),
 *   *Serving* (served here; only listed separately when serving is not
 *   included), *Attended elsewhere* (marked at another location) or *Absent*
 *   (no mark anywhere), so Present + Serving + Attended elsewhere + Absent =
 *   Active members.
 * - A Sunday is *recorded/taken* when at least one attendance row exists for
 *   it at this location. Averages divide by recorded Sundays only.
 * - Attendance rate = Present / Active members (minus those Serving when
 *   serving is listed separately), always from the same members on the same
 *   Sundays. It is never capped because present is a subset of that base.
 */
object ReportBuilder {

    fun build(
        spec: ReportSpec,
        members: List<Person>,
        attendance: List<LegacyAttendance>,
        today: LocalDate = LocalDate.now(),
        generatedAtMillis: Long = System.currentTimeMillis(),
        /** Marks recorded at OTHER locations, used to spot members who
         *  attended or served elsewhere (never absent) and for follow-up. */
        attendanceElsewhere: List<LegacyAttendance> = emptyList()
    ): ReportDocument = when (spec.kind) {
        ReportKind.MONTHLY_SUMMARY ->
            monthlySummary(spec, members, attendance, attendanceElsewhere, generatedAtMillis)
        ReportKind.SUNDAY_SERVICE ->
            sundayService(spec, members, attendance, attendanceElsewhere, generatedAtMillis)
        ReportKind.ROSTER -> roster(spec, members, today, generatedAtMillis)
        ReportKind.TRENDS -> trends(spec, members, attendance, generatedAtMillis)
        ReportKind.FOLLOW_UP ->
            followUp(spec, members, attendance, attendanceElsewhere, generatedAtMillis)
        ReportKind.OVERALL -> overallFallback(spec, members, attendance, generatedAtMillis)
    }

    /** Fallback when called with the legacy date-only inputs; the repository uses OverallReportBuilder for full filters. */
    private fun overallFallback(
        spec: ReportSpec,
        members: List<Person>,
        attendance: List<LegacyAttendance>,
        generatedAtMillis: Long
    ): ReportDocument {
        val (start, end) = OverallReportBuilder.effectiveRange(spec)
        val startDay = start.toEpochDay()
        val endDay = end.toEpochDay()
        val personByUuid = members.associateBy { it.uuid }
        val marks = attendance.filter {
            it.dateEpochDay in startDay..endDay && (spec.includeServing || !it.isServing)
        }
            .mapNotNull { record -> personByUuid[record.personUuid]?.let { record to it } }
            .filter { (_, person) -> spec.includeGuests || !person.isGuest }
        val unique = marks.map { it.first.personUuid }.toSet().size
        return ReportDocument(
            kind = ReportKind.OVERALL,
            title = ReportKind.OVERALL.title,
            subtitle = "${DateUtils.formatShort(start)} – ${DateUtils.formatShort(end)} · Location: ${locationLabel(spec)}",
            generatedAtMillis = generatedAtMillis,
            sections = listOf(
                KpiSection(
                    listOf(
                        Kpi("Total attendance", marks.size.toString()),
                        Kpi("Unique people", unique.toString())
                    )
                )
            ),
            glossary = overallGlossary(spec),
            includeGlossary = spec.includeGlossary,
            locationLabel = locationLabel(spec)
        )
    }

    /** Shared explanations for the Overall report (full and fallback builders). */
    internal fun overallGlossary(spec: ReportSpec): List<GlossaryEntry> = listOf(
        GlossaryEntry("Total attendance", "Every attendance mark in the selected period and filters. One person attending several gatherings counts once for each gathering."),
        GlossaryEntry("Unique people", "How many different people were marked at least once in the period and filters. Attending many gatherings still counts as one person here."),
        GlossaryEntry("Gatherings", "How many gatherings fall in the period and match the location/type filters, whether or not anyone was marked."),
        GlossaryEntry("Serving marks", "Attendance marks recorded with the Serving role (team members serving that day), counted only when serving is included."),
        GlossaryEntry("Period", "The date range covered by this report."),
        GlossaryEntry("Average per gathering", "Total attendance divided by the number of gatherings in the period."),
        GlossaryEntry("Attendance", "Attendance marks counted inside that row's period, location or type."),
        GlossaryEntry("Unique", "Different people counted inside that row — the row version of “Unique people”."),
        GlossaryEntry("Serving", "Serving-role marks counted inside that row."),
        GlossaryEntry(
            "Guests",
            if (spec.includeGuests) "Guest-status people are included in these numbers."
            else "Guest-status people are excluded; turn on “Include guests” in the report setup to count them."
        ),
        GlossaryEntry(
            "Serving team",
            if (spec.includeServing) "Serving-role marks are included in the totals."
            else "Serving-role marks are excluded from the headcount; turn on “Include serving team” to count them."
        )
    )

    // ---------- shared helpers ----------

    /** Location scope words for this spec (resolved by UI/repository; defaults otherwise). */
    internal fun locationLabel(spec: ReportSpec): String =
        spec.locationLabel ?: ReportLocationLabel.defaultLabel(spec.kind)

    /** The location this report is for; unset means Main Church (as in the data layer). */
    internal fun locationUuid(spec: ReportSpec): String =
        spec.locationUuid ?: SyncIds.mainChurchUuid

    /**
     * Home-location rule: a member belongs to their home location, and a
     * member with no home location belongs to Main Church.
     */
    internal fun belongsToLocation(member: Person, locationUuid: String): Boolean =
        member.homeLocationUuid == locationUuid ||
            (member.homeLocationUuid == null && locationUuid == SyncIds.mainChurchUuid)

    /** Non-guest members belonging to the report location. */
    private fun scopedMembers(members: List<Person>, spec: ReportSpec): List<Person> =
        members.filter { !it.isGuest && belongsToLocation(it, locationUuid(spec)) }

    private fun startOfDayMillis(date: LocalDate): Long =
        date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun endOfDayMillis(date: LocalDate): Long =
        date.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() - 1

    internal fun isActiveOn(
        member: Person,
        date: LocalDate,
        firstAttendanceDay: Map<String, Long> = emptyMap()
    ): Boolean {
        val archivedAt = member.archivedAt
        if (archivedAt != null && archivedAt < startOfDayMillis(date)) return false
        if (member.createdAt <= endOfDayMillis(date)) return true
        val first = firstAttendanceDay[member.uuid] ?: return false
        return first <= date.toEpochDay()
    }

    private fun activeOn(
        members: List<Person>,
        date: LocalDate,
        firstAttendanceDay: Map<String, Long> = emptyMap()
    ): List<Person> = members.filter { isActiveOn(it, date, firstAttendanceDay) }

    private fun firstAttendanceDays(attendance: List<LegacyAttendance>): Map<String, Long> =
        attendance.groupBy { it.personUuid }.mapValues { (_, records) ->
            records.minOf { it.dateEpochDay }
        }

    private fun idsOn(attendance: List<LegacyAttendance>, date: LocalDate): Set<String> =
        attendance.filter { it.dateEpochDay == date.toEpochDay() }.map { it.personUuid }.toSet()

    private fun attendeeIdsOn(attendance: List<LegacyAttendance>, date: LocalDate): Set<String> =
        attendance.filter { it.dateEpochDay == date.toEpochDay() && !it.isServing }
            .map { it.personUuid }.toSet()

    private fun servingIdsOn(attendance: List<LegacyAttendance>, date: LocalDate): Set<String> =
        attendance.filter { it.dateEpochDay == date.toEpochDay() && it.isServing }
            .map { it.personUuid }.toSet()

    private fun hasMarksOn(attendance: List<LegacyAttendance>, date: LocalDate): Boolean =
        attendance.any { it.dateEpochDay == date.toEpochDay() }

    /**
     * One Sunday's member buckets. Every active member lands in exactly one
     * bucket, so the invariant always holds by construction.
     */
    private data class DayScope(
        val active: List<Person>,
        val present: List<Person>,
        val serving: List<Person>,
        val elsewhere: List<Person>,
        val absent: List<Person>
    ) {
        /** Rate denominator: active minus those shown as Serving separately. */
        val rateBase: Int get() = (active.size - serving.size).coerceAtLeast(0)
    }

    private fun dayScope(
        active: List<Person>,
        hereAttendeeIds: Set<String>,
        hereServingIds: Set<String>,
        elsewhereIds: Set<String>,
        includeServing: Boolean
    ): DayScope {
        val presentIds = if (includeServing) hereAttendeeIds + hereServingIds else hereAttendeeIds
        val present = active.filter { it.uuid in presentIds }
        val serving = if (includeServing) emptyList()
        else active.filter { it.uuid in hereServingIds && it.uuid !in presentIds }
        val servingIds = serving.map { it.uuid }.toSet()
        val elsewhere = active.filter {
            it.uuid !in presentIds && it.uuid !in servingIds && it.uuid in elsewhereIds
        }
        val elsewhereSet = elsewhere.map { it.uuid }.toSet()
        val absent = active.filter {
            it.uuid !in presentIds && it.uuid !in servingIds && it.uuid !in elsewhereSet
        }
        return DayScope(active, present, serving, elsewhere, absent)
    }

    /** Earliest day a member counts as joined: creation, or first attendance if earlier. */
    private fun effectiveJoinedDay(member: Person, firstAttendanceDay: Map<String, Long>): Long {
        val createdDay = java.time.Instant.ofEpochMilli(member.createdAt)
            .atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
        val first = firstAttendanceDay[member.uuid]
        return if (first == null) createdDay else minOf(createdDay, first)
    }

    private fun sheetOrder(): Comparator<Person> =
        compareBy<Person> { it.profileEnum.ordinal }.thenBy { it.name.lowercase() }

    /**
     * Dual-check counting: age-band rows count the primary profile only,
     * while FT/VISIT rows count members carrying that check in either
     * position — so guest rows can overlap the age-band rows above them.
     */
    private fun matchesProfile(member: Person, profile: Profile): Boolean =
        if (profile.isGuest) member.hasProfile(profile) else member.profileEnum == profile

    private fun percent(part: Int, total: Int): String =
        if (total <= 0) "—" else "${(part * 100.0 / total).roundToInt()}%"

    private fun oneDecimal(value: Double): String = "%.1f".format(value)

    private fun shortMonth(month: YearMonth): String =
        month.format(java.time.format.DateTimeFormatter.ofPattern("MMM yyyy"))

    /** "Also present (not counted above): 1 guest · 1 member from another location." */
    internal fun alsoPresentText(guests: Int, elsewhere: Int): String? {
        val parts = buildList {
            if (guests > 0) add("$guests guest${if (guests == 1) "" else "s"}")
            if (elsewhere > 0) {
                add(
                    "$elsewhere member${if (elsewhere == 1) "" else "s"} from " +
                        if (elsewhere == 1) "another location" else "other locations"
                )
            }
        }
        return if (parts.isEmpty()) null
        else "Also present (not counted above): ${parts.joinToString(" · ")}."
    }

    // ---------- monthly summary ----------

    private fun monthlySummary(
        spec: ReportSpec,
        members: List<Person>,
        attendance: List<LegacyAttendance>,
        attendanceElsewhere: List<LegacyAttendance>,
        generatedAtMillis: Long
    ): ReportDocument {
        val month = spec.month
        val (_, monthEnd) = DateUtils.monthRange(month)
        val sundays = DateUtils.sundaysOf(month)
        val firstDays = firstAttendanceDays(attendance)
        val scoped = scopedMembers(members, spec)
        val includeServing = spec.includeServing
        val memberById = members.associateBy { it.uuid }
        val activeAtEnd = activeOn(scoped, monthEnd, firstDays)

        val scopes = sundays.associateWith { sunday ->
            dayScope(
                active = activeOn(scoped, sunday, firstDays),
                hereAttendeeIds = attendeeIdsOn(attendance, sunday),
                hereServingIds = servingIdsOn(attendance, sunday),
                elsewhereIds = idsOn(attendanceElsewhere, sunday),
                includeServing = includeServing
            )
        }
        val recordedSundays = sundays.filter { hasMarksOn(attendance, it) }
        val recordedScopes = recordedSundays.map { scopes.getValue(it) }
        // Both sides of the rate come from the same members on the same Sundays.
        val ratePresent = recordedScopes.sumOf { it.present.size }
        val rateBase = recordedScopes.sumOf { it.rateBase }

        val sundayRows = sundays.map { sunday ->
            val scope = scopes.getValue(sunday)
            val presentIds = if (includeServing) {
                attendeeIdsOn(attendance, sunday) + servingIdsOn(attendance, sunday)
            } else {
                attendeeIdsOn(attendance, sunday)
            }
            val presentPeople = presentIds.mapNotNull { memberById[it] }
            buildList {
                add(DateUtils.formatSheetWeek(sunday))
                add(scope.present.size.toString())
                if (!includeServing) add(scope.serving.size.toString())
                add(scope.elsewhere.size.toString())
                add(scope.absent.size.toString())
                add(presentPeople.count { it.hasProfile(Profile.FT) }.toString())
                add(presentPeople.count { it.hasProfile(Profile.VISIT) }.toString())
                add(percent(scope.present.size, scope.rateBase))
            }
        }

        val scopedIds = scoped.map { it.uuid }.toSet()
        val monthMarks = attendance.filter {
            YearMonth.from(DateUtils.fromEpochDay(it.dateEpochDay)) == month &&
                (includeServing || !it.isServing) &&
                it.personUuid in scopedIds
        }
        val uniqueAttendees = monthMarks.map { it.personUuid }.toSet().size
        val totalMarks = monthMarks.size
        val takenSundays = recordedSundays.size
        val avgPerSunday = if (takenSundays == 0) 0.0 else totalMarks.toDouble() / takenSundays

        val profileRows = Profile.entries.map { profile ->
            val active = activeAtEnd.count { matchesProfile(it, profile) }
            val attendedIds = monthMarks
                .mapNotNull { memberById[it.personUuid] }
                .filter { matchesProfile(it, profile) }
                .map { it.uuid }.toSet()
            val marks = monthMarks.count { memberById[it.personUuid]?.let { m -> matchesProfile(m, profile) } == true }
            listOf(
                "${profile.code} — ${profile.title}",
                active.toString(),
                attendedIds.size.toString(),
                marks.toString(),
                if (totalMarks == 0) "—" else percent(marks, totalMarks)
            )
        }

        val monthPresentIds = attendance
            .filter { YearMonth.from(DateUtils.fromEpochDay(it.dateEpochDay)) == month }
            .map { it.personUuid }.toSet()
        val presentPeople = monthPresentIds.mapNotNull { memberById[it] }
        val alsoPresent = alsoPresentText(
            guests = presentPeople.count { it.isGuest },
            elsewhere = presentPeople.count {
                !it.isGuest && !belongsToLocation(it, locationUuid(spec))
            }
        )

        val sundayHeaders = buildList {
            add("Sunday")
            add("Present")
            if (!includeServing) add("Serving")
            add("Attended elsewhere")
            add("Absent")
            add("First-timers")
            add("Visitors")
            add("Attendance rate")
        }
        val sundayWeights = buildList {
            add(1.45f); add(0.78f)
            if (!includeServing) add(0.78f)
            add(1.4f); add(0.7f); add(1f); add(0.78f); add(1.28f)
        }

        return ReportDocument(
            kind = spec.kind,
            title = ReportKind.MONTHLY_SUMMARY.title,
            subtitle = "For the Month of: ${DateUtils.formatMonthYear(month)} · Location: ${locationLabel(spec)}",
            generatedAtMillis = generatedAtMillis,
            sections = buildList {
                add(
                    KpiSection(
                        listOf(
                            Kpi("Active members", activeAtEnd.size.toString()),
                            Kpi("Unique attendees", uniqueAttendees.toString()),
                            Kpi("Total attendances", totalMarks.toString()),
                            Kpi("Avg per Sunday", oneDecimal(avgPerSunday)),
                            Kpi("Sundays recorded", "$takenSundays of ${sundays.size}"),
                            Kpi("Attendance rate", percent(ratePresent, rateBase))
                        )
                    )
                )
                add(
                    TableSection(
                        title = "Sunday by Sunday",
                        headers = sundayHeaders,
                        rows = sundayRows,
                        columnWeights = sundayWeights,
                        aligns = listOf(CellAlign.LEFT) + List(sundayHeaders.size - 1) { CellAlign.CENTER }
                    )
                )
                add(
                    ChartSection(
                        title = "Present per Sunday",
                        labels = sundays.map { DateUtils.formatSheetWeekShort(it) },
                        values = sundays.map { scopes.getValue(it).present.size.toDouble() }
                    )
                )
                add(
                    TableSection(
                        title = "By profile",
                        headers = listOf("Profile", "Active", "Attended", "Attendances", "Share"),
                        rows = profileRows,
                        columnWeights = listOf(2.4f, 1f, 1.1f, 1f, 1f),
                        aligns = listOf(
                            CellAlign.LEFT, CellAlign.CENTER, CellAlign.CENTER,
                            CellAlign.CENTER, CellAlign.CENTER
                        )
                    )
                )
                alsoPresent?.let { add(ParagraphSection(it)) }
            },
            footnotes = listOf(
                "Averages divide by Sundays with attendance recorded ($takenSundays of ${sundays.size}).",
                "Active members are counted as of ${DateUtils.formatShort(monthEnd)}; the rate uses each recorded Sunday's own active members.",
                "FT/VISIT counts include members whose age profile is also counted in M/W/YA/KKB/KIDS above, so profile rows can overlap."
            ),
            glossary = buildList {
                add(GlossaryEntry("Active members", "Non-guest members active as of the end of this month, with a home location matching this report (no home location counts under Main Church): created on or before month end (or already attending by then) and not archived before it."))
                add(GlossaryEntry("Unique attendees", "How many different members of this location were marked present at least once this month. Attending every Sunday still counts as one person here."))
                add(GlossaryEntry("Total attendances", "Every present mark by this location's members this month, counted per Sunday: one person attending 4 Sundays counts 4 times."))
                add(GlossaryEntry("Avg per Sunday", "Total attendances divided by the Sundays that have attendance recorded. Sundays with no one marked are left out entirely."))
                add(GlossaryEntry("Sundays recorded", "Sundays in this month with at least one attendance mark at this location, out of all Sundays in the month."))
                add(GlossaryEntry("Attendance rate", "Present divided by the members counted for the rate (Active members minus those Serving, when serving is listed separately), using the same members on the same recorded Sundays. Never more than 100%."))
                add(GlossaryEntry("Present", "Members of this location marked present on that Sunday. Serving counts here only when serving is included."))
                if (!includeServing) add(GlossaryEntry("Serving", "Members of this location who served that Sunday. They are not counted present or absent, and are left out of the rate denominator."))
                add(GlossaryEntry("Attended elsewhere", "Members of this location marked at another location's gathering that Sunday. They are not counted absent, but they are not counted present here either."))
                add(GlossaryEntry("Absent", "Members of this location active that Sunday with no attendance mark anywhere."))
                add(GlossaryEntry("First-timers / Visitors", "People marked present that Sunday whose profile carries the FT (First Timer) or VISIT (Visitor) check, in either profile position."))
                add(GlossaryEntry("Active", "Members of this profile counted as active (see “Active members”). Age-band rows use the primary profile only; FT/VISIT rows count members carrying that check anywhere, so rows can overlap."))
                add(GlossaryEntry("Attended", "How many different people of this profile were marked at least once this month."))
                add(GlossaryEntry("Attendances", "Every present mark for this profile this month, counted per Sunday."))
                add(GlossaryEntry("Share", "This profile's attendances as a percentage of the month's total attendances."))
                add(GlossaryEntry("Profile", "The member profile group: M, W, YA, KKB, KIDS by age band, plus FT (First Timer) and VISIT (Visitor) guest checks."))
            },
            includeGlossary = spec.includeGlossary,
            locationLabel = locationLabel(spec)
        )
    }

    // ---------- sunday service ----------

    private fun sundayService(
        spec: ReportSpec,
        members: List<Person>,
        attendance: List<LegacyAttendance>,
        attendanceElsewhere: List<LegacyAttendance>,
        generatedAtMillis: Long
    ): ReportDocument {
        val sunday = spec.sunday ?: DateUtils.defaultSunday(spec.month) ?: spec.asOf
        val firstDays = firstAttendanceDays(attendance)
        val scoped = scopedMembers(members, spec)
        val includeServing = spec.includeServing
        val active = activeOn(scoped, sunday, firstDays)
        val scope = dayScope(
            active = active,
            hereAttendeeIds = attendeeIdsOn(attendance, sunday),
            hereServingIds = servingIdsOn(attendance, sunday),
            elsewhereIds = idsOn(attendanceElsewhere, sunday),
            includeServing = includeServing
        )
        val presentPersons = scope.present.sortedWith(sheetOrder())
        val servingPersons = scope.serving.sortedWith(sheetOrder())
        val elsewherePersons = scope.elsewhere.sortedWith(sheetOrder())
        val absentPersons = scope.absent.sortedWith(sheetOrder())

        // Guests present at Sunday service appear in guest tables (under FT/VISIT),
        // but never in member active/absent tables.
        val presentIds = attendeeIdsOn(attendance, sunday)
        val presentGuests = members.filter { it.isGuest && it.uuid in presentIds }.sortedWith(sheetOrder())
        val guestProfilePeople = presentPersons + presentGuests
        val ftPresent = guestProfilePeople.filter { it.hasProfile(Profile.FT) }
        val visitPresent = guestProfilePeople.filter { it.hasProfile(Profile.VISIT) }

        val markerById = members.associateBy { it.uuid }
        val allPresentIds = idsOn(attendance, sunday)
        val presentPeople = allPresentIds.mapNotNull { markerById[it] }
        val alsoPresent = alsoPresentText(
            guests = presentPeople.count { it.isGuest },
            elsewhere = presentPeople.count {
                !it.isGuest && !belongsToLocation(it, locationUuid(spec))
            }
        )

        val profileRows = Profile.entries.map { profile ->
            val pActive = active.count { matchesProfile(it, profile) }
            val pPresent = presentPersons.count { matchesProfile(it, profile) }
            val pServing = servingPersons.count { matchesProfile(it, profile) }
            val pElsewhere = elsewherePersons.count { matchesProfile(it, profile) }
            val pAbsent = absentPersons.count { matchesProfile(it, profile) }
            buildList {
                add("${profile.code} — ${profile.title}")
                add(pActive.toString())
                add(pPresent.toString())
                if (!includeServing) add(pServing.toString())
                add(pElsewhere.toString())
                add(pAbsent.toString())
                add(percent(pPresent, (pActive - pServing).coerceAtLeast(0)))
            }
        } + listOf(
            buildList {
                add("TOTAL")
                add(scope.active.size.toString())
                add(scope.present.size.toString())
                if (!includeServing) add(scope.serving.size.toString())
                add(scope.elsewhere.size.toString())
                add(scope.absent.size.toString())
                add(percent(scope.present.size, scope.rateBase))
            }
        )

        fun guestTable(title: String, rows: List<Person>): ReportSection =
            if (rows.isEmpty()) {
                ParagraphSection("$title: none.")
            } else {
                TableSection(
                    title = title,
                    headers = listOf("Name", "Cellphone"),
                    rows = rows.map { listOf(it.name, it.phone.ifBlank { "—" }) },
                    columnWeights = listOf(2f, 1.2f)
                )
            }

        fun memberTable(title: String, rows: List<Person>): ReportSection =
            if (rows.isEmpty()) {
                ParagraphSection("$title: none.")
            } else {
                TableSection(
                    title = title,
                    headers = listOf("Name", "Profile"),
                    rows = rows.map { listOf(it.name, it.profileDisplayCode) },
                    columnWeights = listOf(2f, 1f),
                    aligns = listOf(CellAlign.LEFT, CellAlign.CENTER)
                )
            }

        val allMarks = attendance + attendanceElsewhere
        val lastAttended = { personUuid: String ->
            allMarks.filter { it.personUuid == personUuid && it.dateEpochDay < sunday.toEpochDay() }
                .maxByOrNull { it.dateEpochDay }
                ?.let { DateUtils.formatShort(DateUtils.fromEpochDay(it.dateEpochDay)) }
                ?: "Never"
        }

        val profileHeaders = buildList {
            add("Profile")
            add("Active")
            add("Present")
            if (!includeServing) add("Serving")
            add("Elsewhere")
            add("Absent")
            add("Attendance rate")
        }

        return ReportDocument(
            kind = spec.kind,
            title = ReportKind.SUNDAY_SERVICE.title,
            subtitle = "${DateUtils.formatDisplay(sunday)} · Location: ${locationLabel(spec)}",
            generatedAtMillis = generatedAtMillis,
            sections = buildList {
                add(
                    KpiSection(
                        buildList {
                            add(Kpi("Active members", scope.active.size.toString()))
                            add(Kpi("Present", scope.present.size.toString()))
                            if (!includeServing) add(Kpi("Serving", scope.serving.size.toString()))
                            add(Kpi("Attended elsewhere", scope.elsewhere.size.toString()))
                            add(Kpi("Absent", scope.absent.size.toString()))
                            add(Kpi("Attendance rate", percent(scope.present.size, scope.rateBase)))
                            add(Kpi("First-timers present", ftPresent.size.toString()))
                            add(Kpi("Visitors present", visitPresent.size.toString()))
                        }
                    )
                )
                add(
                    TableSection(
                        title = "Attendance by profile",
                        headers = profileHeaders,
                        rows = profileRows,
                        columnWeights = buildList {
                            add(2.1f); add(0.9f); add(0.9f)
                            if (!includeServing) add(0.85f)
                            add(1f); add(0.9f); add(1.2f)
                        },
                        aligns = listOf(CellAlign.LEFT) + List(profileHeaders.size - 1) { CellAlign.CENTER }
                    )
                )
                add(guestTable("First-timers present", ftPresent))
                add(guestTable("Visitors present", visitPresent))
                if (!includeServing) add(memberTable("Serving (not counted in rate)", servingPersons))
                add(memberTable("Attended elsewhere (not counted here)", elsewherePersons))
                alsoPresent?.let { add(ParagraphSection(it)) }
                add(
                    if (absentPersons.isEmpty()) {
                        ParagraphSection("Absent members: none.")
                    } else {
                        TableSection(
                            title = "Absent members (follow-up list)",
                            headers = listOf("Name", "Profile", "Cellphone", "Last attended"),
                            rows = absentPersons.map { member ->
                                listOf(
                                    member.name,
                                    member.profileDisplayCode,
                                    member.phone.ifBlank { "—" },
                                    lastAttended(member.uuid)
                                )
                            },
                            columnWeights = listOf(2f, 0.8f, 1.2f, 1.2f)
                        )
                    }
                )
            },
            footnotes = listOf(
                "Active members are those created on or before this Sunday and not archived before it; a member with attendance recorded before their creation date (e.g. after a restore) counts from their first attended Sunday.",
                "FT/VISIT counts include members whose age profile is also counted in M/W/YA/KKB/KIDS, so profile rows can overlap."
            ),
            glossary = buildList {
                add(GlossaryEntry("Active members", "Non-guest members active on this Sunday, with a home location matching this report (no home location counts under Main Church): created on or before it (or already attending by then) and not archived before it."))
                add(GlossaryEntry("Present", "Active members of this location marked present this Sunday. Serving counts here only when serving is included; guest-status people are listed separately and never counted here."))
                if (!includeServing) add(GlossaryEntry("Serving", "Active members of this location who served this Sunday. They are not counted present or absent, and are left out of the rate denominator."))
                add(GlossaryEntry("Attended elsewhere", "Active members of this location marked at another location's gathering this Sunday. They are not counted absent, but they are not counted present here either."))
                add(GlossaryEntry("Absent", "Active members of this location with no attendance mark anywhere this Sunday — the follow-up list at the bottom."))
                add(GlossaryEntry("Attendance rate", "Present divided by the members counted for the rate (Active members minus those Serving, when serving is listed separately). Never more than 100%."))
                add(GlossaryEntry("First-timers present", "People marked present this Sunday carrying the FT (First Timer) check, including guest-status people."))
                add(GlossaryEntry("Visitors present", "People marked present this Sunday carrying the VISIT (Visitor) check, including guest-status people."))
                add(GlossaryEntry("Active", "Members of this profile active on this Sunday. Age-band rows use the primary profile only; FT/VISIT rows count members carrying that check anywhere, so rows can overlap."))
                add(GlossaryEntry("Rate", "Present divided by the profile's active members minus those serving, for that row."))
                add(GlossaryEntry("Last attended", "The most recent gathering before this one, at any location, that the member was marked present or serving; “Never” if there is none."))
                add(GlossaryEntry("Cellphone", "The member's phone number on file, shown for follow-up calls; “—” means none recorded."))
            },
            includeGlossary = spec.includeGlossary,
            locationLabel = locationLabel(spec)
        )
    }

    // ---------- roster ----------

    private fun roster(
        spec: ReportSpec,
        members: List<Person>,
        today: LocalDate,
        generatedAtMillis: Long
    ): ReportDocument {
        val listed = members
            .filter { belongsToLocation(it, locationUuid(spec)) }
            .filter { !it.isGuest }
            .filter { spec.includeArchived || !it.isArchived }
            .filter { spec.profileFilter == null || it.hasProfile(spec.profileFilter) }
            .sortedWith(sheetOrder())

        val rows = listed.mapIndexed { index, member ->
            listOf(
                (index + 1).toString(),
                member.name,
                member.profileDisplayCode,
                DateUtils.ageOf(member, today)?.toString() ?: "—",
                member.genderEnum?.label ?: "—",
                member.phone.ifBlank { "—" },
                if (member.isArchived) "Archived" else "Active"
            )
        }

        val subtitle = buildString {
            append("As of ${DateUtils.formatDisplay(today)}")
            append(" · Home location: ${locationLabel(spec)}")
            spec.profileFilter?.let { append(" · ${it.code} — ${it.title} only") }
            if (spec.includeArchived) append(" · includes archived members")
        }

        return ReportDocument(
            kind = spec.kind,
            title = ReportKind.ROSTER.title,
            subtitle = subtitle,
            generatedAtMillis = generatedAtMillis,
            sections = listOf(
                KpiSection(
                    listOf(
                        Kpi("Persons listed", listed.size.toString()),
                        Kpi("Active", listed.count { !it.isArchived }.toString()),
                        Kpi("Archived", listed.count { it.isArchived }.toString()),
                        Kpi(
                            "Profiles represented",
                            listed.flatMap { it.allProfileEnums }.toSet().size.toString()
                        )
                    )
                ),
                if (rows.isEmpty()) {
                    ParagraphSection("No members match these filters.")
                } else {
                    TableSection(
                        title = "Directory (by profile, then alphabetical)",
                        headers = listOf("No.", "Name", "Profile", "Age", "Gender", "Cellphone", "Status"),
                        rows = rows,
                        columnWeights = listOf(0.5f, 2.2f, 0.8f, 0.6f, 0.9f, 1.3f, 0.9f),
                        aligns = listOf(
                            CellAlign.CENTER, CellAlign.LEFT, CellAlign.CENTER, CellAlign.CENTER,
                            CellAlign.CENTER, CellAlign.LEFT, CellAlign.CENTER
                        )
                    )
                }
            ),
            glossary = listOf(
                GlossaryEntry("Persons listed", "Non-guest people matching this report's filters (home location, profile filter and archived on/off), as of the date in the subtitle."),
                GlossaryEntry("Active", "Listed people who are not archived."),
                GlossaryEntry("Archived", "Listed people archived in the app. They keep their history but are hidden unless “include archived” is on."),
                GlossaryEntry("Profiles represented", "How many different profile checks appear among listed people. A member with two checks (e.g. YA + FT) counts toward both."),
                GlossaryEntry("Profile", "The member's check(s): primary age profile plus any FT/VISIT second check, shown like “YA + FT”."),
                GlossaryEntry("Age", "Age in years computed from the member's birthdate as of the subtitle date; “—” when no birthdate is recorded."),
                GlossaryEntry("Gender", "Recorded gender (Male/Female), or “—” when not specified."),
                GlossaryEntry("Cellphone", "The member's phone number on file; “—” means none recorded."),
                GlossaryEntry("Status", "Active, or Archived when the member has been archived.")
            ),
            includeGlossary = spec.includeGlossary,
            locationLabel = locationLabel(spec)
        )
    }

    // ---------- trends ----------

    private fun trends(
        spec: ReportSpec,
        members: List<Person>,
        attendance: List<LegacyAttendance>,
        generatedAtMillis: Long
    ): ReportDocument {
        val months = (0 until spec.monthsBack.coerceAtLeast(1))
            .map { spec.month.minusMonths(it.toLong()) }
            .reversed()
        val firstDays = firstAttendanceDays(attendance)
        val scoped = scopedMembers(members, spec)
        val scopedIds = scoped.map { it.uuid }.toSet()
        val includeServing = spec.includeServing

        data class MonthStat(
            val month: YearMonth, val recorded: Int, val marks: Int,
            val avg: Double, val unique: Int, val rate: String
        )

        val stats = months.map { month ->
            val marks = attendance.filter {
                YearMonth.from(DateUtils.fromEpochDay(it.dateEpochDay)) == month &&
                    (includeServing || !it.isServing) &&
                    it.personUuid in scopedIds
            }
            val recordedSundays = DateUtils.sundaysOf(month).filter { hasMarksOn(attendance, it) }
            var presentSum = 0
            var rateBaseSum = 0
            for (sunday in recordedSundays) {
                val scope = dayScope(
                    active = activeOn(scoped, sunday, firstDays),
                    hereAttendeeIds = attendeeIdsOn(attendance, sunday),
                    hereServingIds = servingIdsOn(attendance, sunday),
                    elsewhereIds = emptySet(),
                    includeServing = includeServing
                )
                presentSum += scope.present.size
                rateBaseSum += scope.rateBase
            }
            val recorded = recordedSundays.size
            val unique = marks.map { it.personUuid }.toSet().size
            val avg = if (recorded == 0) 0.0 else marks.size.toDouble() / recorded
            val rate = percent(presentSum, rateBaseSum)
            MonthStat(month, recorded, marks.size, avg, unique, rate)
        }
        val best = stats.maxByOrNull { it.avg }
        val lowest = stats.filter { it.recorded > 0 }.minByOrNull { it.avg }
        val latest = stats.last()

        return ReportDocument(
            kind = spec.kind,
            title = ReportKind.TRENDS.title,
            subtitle = "${DateUtils.formatMonthYear(months.first())} – ${DateUtils.formatMonthYear(months.last())} · Location: ${locationLabel(spec)}",
            generatedAtMillis = generatedAtMillis,
            sections = listOf(
                KpiSection(
                    listOf(
                        Kpi("Months covered", stats.size.toString()),
                        Kpi("Latest month avg", oneDecimal(latest.avg)),
                        Kpi(
                            "Best month",
                            best?.let { "${shortMonth(it.month)} · ${oneDecimal(it.avg)}" } ?: "—"
                        ),
                        Kpi(
                            "Lowest recorded month",
                            lowest?.let { "${shortMonth(it.month)} · ${oneDecimal(it.avg)}" } ?: "—"
                        )
                    )
                ),
                ChartSection(
                    title = "Average attendance per Sunday",
                    labels = stats.map {
                        it.month.format(java.time.format.DateTimeFormatter.ofPattern("MMM yy"))
                    },
                    values = stats.map { it.avg }
                ),
                TableSection(
                    title = "Month by month",
                    headers = listOf("Month", "Sundays", "Marks", "Avg / Sunday", "Unique people", "Attendance rate"),
                    rows = stats.map { s ->
                        listOf(
                            DateUtils.formatMonthYear(s.month),
                            s.recorded.toString(),
                            s.marks.toString(),
                            if (s.recorded == 0) "—" else oneDecimal(s.avg),
                            s.unique.toString(),
                            s.rate
                        )
                    },
                    columnWeights = listOf(1.5f, 1.15f, 0.85f, 1f, 1.05f, 1.35f),
                    aligns = listOf(
                        CellAlign.LEFT, CellAlign.CENTER, CellAlign.CENTER,
                        CellAlign.CENTER, CellAlign.CENTER, CellAlign.CENTER
                    )
                )
            ),
            footnotes = listOf(
                "Rate uses the same members on the same recorded Sundays: Present divided by active members minus those serving (when serving is not included).",
                "Months with no recorded Sunday show “—” for the average."
            ),
            glossary = listOf(
                GlossaryEntry("Months covered", "How many months this trends report spans."),
                GlossaryEntry("Latest month avg", "Average attendance per recorded Sunday in the most recent month of the range."),
                GlossaryEntry("Best month", "The month with the highest average attendance per recorded Sunday, with that average."),
                GlossaryEntry("Lowest recorded month", "The month with the lowest average among months that have at least one recorded Sunday, with that average."),
                GlossaryEntry("Sundays", "Sundays in that month with at least one attendance mark at this location. Averages ignore Sundays with no marks."),
                GlossaryEntry("Marks", "Every present mark that month by this location's members, counted per Sunday: one person attending 4 Sundays counts 4 times."),
                GlossaryEntry("Avg / Sunday", "That month's marks divided by its recorded Sundays; “—” when no Sunday was recorded."),
                GlossaryEntry("Unique people", "How many different members of this location were marked at least once that month."),
                GlossaryEntry("Attendance rate", "Present divided by Active members (minus those Serving when serving is not included), from the same members on the same recorded Sundays. Never more than 100%.")
            ),
            includeGlossary = spec.includeGlossary,
            locationLabel = locationLabel(spec)
        )
    }

    // ---------- follow-up ----------

    private fun followUp(
        spec: ReportSpec,
        members: List<Person>,
        attendance: List<LegacyAttendance>,
        attendanceElsewhere: List<LegacyAttendance>,
        generatedAtMillis: Long
    ): ReportDocument {
        val asOf = spec.sunday ?: spec.asOf
        // Attendance or serving at ANY location ends a streak and counts as
        // "last attended", whatever the serving toggle says.
        val combined = attendance + attendanceElsewhere
        val recordedSundays = combined
            .map { it.dateEpochDay }
            .toSet()
            .filter { it <= asOf.toEpochDay() }
            .sortedDescending()
        val presentByDate = recordedSundays.associateWith { day ->
            idsOn(combined, DateUtils.fromEpochDay(day))
        }
        val firstDays = firstAttendanceDays(combined)

        val flagged = members
            .filter { belongsToLocation(it, locationUuid(spec)) }
            .filter { !it.isGuest && !it.isArchived && isActiveOn(it, asOf, firstDays) }
            .map { member ->
                var streak = 0
                val joinedDay = effectiveJoinedDay(member, firstDays)
                for (day in recordedSundays) {
                    // Sundays before the member joined don't count.
                    if (day < joinedDay) break
                    if (member.uuid in presentByDate.getValue(day)) break
                    streak++
                }
                val last = combined
                    .filter { it.personUuid == member.uuid && it.dateEpochDay <= asOf.toEpochDay() }
                    .maxByOrNull { it.dateEpochDay }
                Triple(member, streak, last)
            }
            .filter { (_, streak, _) -> streak >= spec.absentThreshold.coerceAtLeast(1) }
            .sortedWith(compareByDescending<Triple<Person, Int, LegacyAttendance?>> { it.second }
                .thenBy { it.first.name.lowercase() })

        val rows = flagged.mapIndexed { index, (member, streak, last) ->
            listOf(
                (index + 1).toString(),
                member.name,
                member.profileDisplayCode,
                member.phone.ifBlank { "—" },
                last?.let { DateUtils.formatShort(DateUtils.fromEpochDay(it.dateEpochDay)) } ?: "Never",
                streak.toString()
            )
        }

        return ReportDocument(
            kind = spec.kind,
            title = ReportKind.FOLLOW_UP.title,
            subtitle = "Absent for at least ${spec.absentThreshold} recorded Sundays in a row · As of ${DateUtils.formatDisplay(asOf)} · Location: ${locationLabel(spec)}",
            generatedAtMillis = generatedAtMillis,
            sections = listOf(
                KpiSection(
                    listOf(
                        Kpi("Recorded Sundays considered", recordedSundays.size.toString()),
                        Kpi("Members flagged", flagged.size.toString()),
                        Kpi("Absence threshold", "${spec.absentThreshold} in a row"),
                        Kpi("As of", DateUtils.formatShort(asOf))
                    )
                ),
                if (rows.isEmpty()) {
                    ParagraphSection("No active member has missed ${spec.absentThreshold} recorded Sundays in a row. Praise God!")
                } else {
                    TableSection(
                        title = "Persons to follow up",
                        headers = listOf("No.", "Name", "Profile", "Cellphone", "Last attended", "Missed in a row"),
                        rows = rows,
                        columnWeights = listOf(0.5f, 2f, 0.8f, 1.2f, 1.2f, 1.1f),
                        aligns = listOf(
                            CellAlign.CENTER, CellAlign.LEFT, CellAlign.CENTER,
                            CellAlign.LEFT, CellAlign.CENTER, CellAlign.CENTER
                        )
                    )
                }
            ),
            footnotes = listOf(
                "Only Sundays with attendance recorded are counted; unrecorded Sundays are skipped, not treated as absences.",
                "Archived members are excluded. “Never” means the member has no attendance record on or before the as-of date."
            ),
            glossary = listOf(
                GlossaryEntry("Recorded Sundays considered", "Sundays up to the as-of date that have at least one attendance mark anywhere. Only these Sundays can count as “missed”."),
                GlossaryEntry("Members flagged", "Active, non-guest members whose current absence streak (below) reaches the threshold — the follow-up call list."),
                GlossaryEntry("Absence threshold", "The streak length a member must reach to be flagged: absent for this many recorded Sundays in a row."),
                GlossaryEntry("As of", "The date this report counts up to. Sundays after it are ignored."),
                GlossaryEntry("Missed in a row", "Consecutive recorded Sundays, counting backward from the as-of date, that the member was not marked present or serving at ANY location. Sundays before the member joined don't count, and an unrecorded Sunday is skipped rather than counted."),
                GlossaryEntry("Last attended", "The member's most recent mark on or before the as-of date at any location, attending or serving, or “Never” when they have none."),
                GlossaryEntry("Cellphone", "The member's phone number on file, for follow-up calls; “—” means none recorded.")
            ),
            includeGlossary = spec.includeGlossary,
            locationLabel = locationLabel(spec)
        )
    }
}
