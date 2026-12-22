package ph.jiln.attendance.report

import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.LegacyAttendance
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.Profile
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
 * - A Sunday is *recorded/taken* when at least one attendance row exists
 *   for it. Averages divide by recorded Sundays only.
 * - Attendance rate = present (or average present) / active members.
 */
object ReportBuilder {

    fun build(
        spec: ReportSpec,
        members: List<Person>,
        attendance: List<LegacyAttendance>,
        today: LocalDate = LocalDate.now(),
        generatedAtMillis: Long = System.currentTimeMillis()
    ): ReportDocument = when (spec.kind) {
        ReportKind.MONTHLY_SUMMARY -> monthlySummary(spec, members, attendance, generatedAtMillis)
        ReportKind.SUNDAY_SERVICE -> sundayService(spec, members, attendance, generatedAtMillis)
        ReportKind.ROSTER -> roster(spec, members, today, generatedAtMillis)
        ReportKind.TRENDS -> trends(spec, members, attendance, generatedAtMillis)
        ReportKind.FOLLOW_UP -> followUp(spec, members, attendance, generatedAtMillis)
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
        val marks = attendance.filter { it.dateEpochDay in startDay..endDay }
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

    private fun presentIdsOn(attendance: List<LegacyAttendance>, date: LocalDate): Set<String> =
        attendance.filter { it.dateEpochDay == date.toEpochDay() }.map { it.personUuid }.toSet()

    private fun activeOn(
        members: List<Person>,
        date: LocalDate,
        firstAttendanceDay: Map<String, Long> = emptyMap()
    ): List<Person> = members.filter { isActiveOn(it, date, firstAttendanceDay) }

    private fun firstAttendanceDays(attendance: List<LegacyAttendance>): Map<String, Long> =
        attendance.groupBy { it.personUuid }.mapValues { (_, records) ->
            records.minOf { it.dateEpochDay }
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

    // ---------- monthly summary ----------

    private fun monthlySummary(
        spec: ReportSpec,
        members: List<Person>,
        attendance: List<LegacyAttendance>,
        generatedAtMillis: Long
    ): ReportDocument {
        val month = spec.month
        val (_, monthEnd) = DateUtils.monthRange(month)
        val sundays = DateUtils.sundaysOf(month)
        val firstDays = firstAttendanceDays(attendance)
        val activeAtEnd = activeOn(members.filter { !it.isGuest }, monthEnd, firstDays)
        val memberById = members.associateBy { it.uuid }

        val sundayRows = sundays.map { sunday ->
            val present = presentIdsOn(attendance, sunday)
            val presentPersons = present.mapNotNull { memberById[it] }
            val active = activeOn(members.filter { !it.isGuest }, sunday, firstDays).size
            val absent = (active - presentPersons.count { isActiveOn(it, sunday, firstDays) }).coerceAtLeast(0)
            listOf(
                DateUtils.formatSheetWeek(sunday),
                present.size.toString(),
                absent.toString(),
                presentPersons.count { it.hasProfile(Profile.FT) }.toString(),
                presentPersons.count { it.hasProfile(Profile.VISIT) }.toString(),
                percent(present.size, active)
            )
        }
        val takenSundays = sundays.count { presentIdsOn(attendance, it).isNotEmpty() }
        val monthMarks = attendance.filter {
            YearMonth.from(DateUtils.fromEpochDay(it.dateEpochDay)) == month
        }
        val uniqueAttendees = monthMarks.map { it.personUuid }.toSet().size
        val totalMarks = monthMarks.size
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

        return ReportDocument(
            kind = spec.kind,
            title = ReportKind.MONTHLY_SUMMARY.title,
            subtitle = "For the Month of: ${DateUtils.formatMonthYear(month)} · Location: ${locationLabel(spec)}",
            generatedAtMillis = generatedAtMillis,
            sections = listOf(
                KpiSection(
                    listOf(
                        Kpi("Active members", activeAtEnd.size.toString()),
                        Kpi("Unique attendees", uniqueAttendees.toString()),
                        Kpi("Total attendances", totalMarks.toString()),
                        Kpi("Avg per Sunday", oneDecimal(avgPerSunday)),
                        Kpi("Sundays recorded", "$takenSundays of ${sundays.size}"),
                        Kpi("Attendance rate", percent(avgPerSunday.roundToInt(), activeAtEnd.size))
                    )
                ),
                TableSection(
                    title = "Sunday by Sunday",
                    headers = listOf("Sunday", "Present", "Absent", "First-timers", "Visitors", "Attendance rate"),
                    rows = sundayRows,
                    columnWeights = listOf(2f, 1f, 1f, 1.05f, 1f, 1.35f),
                    aligns = listOf(
                        CellAlign.LEFT, CellAlign.CENTER, CellAlign.CENTER,
                        CellAlign.CENTER, CellAlign.CENTER, CellAlign.CENTER
                    )
                ),
                ChartSection(
                    title = "Present per Sunday",
                    labels = sundays.map { DateUtils.formatSheetWeekShort(it) },
                    values = sundays.map { presentIdsOn(attendance, it).size.toDouble() }
                ),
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
            ),
            footnotes = listOf(
                "Averages divide by Sundays with attendance recorded ($takenSundays of ${sundays.size}).",
                "Active members are counted as of ${DateUtils.formatShort(monthEnd)}.",
                "FT/VISIT counts include members whose age profile is also counted in M/W/YA/KKB/KIDS above, so profile rows can overlap."
            ),
            glossary = listOf(
                GlossaryEntry("Active members", "Non-guest members active as of the end of this month: created on or before month end (or already attending by then) and not archived before it."),
                GlossaryEntry("Unique attendees", "How many different people were marked present at least once this month. Attending every Sunday still counts as one person here."),
                GlossaryEntry("Total attendances", "Every present mark this month, counted per Sunday: one person attending 4 Sundays counts 4 times."),
                GlossaryEntry("Avg per Sunday", "Total attendances divided by the Sundays that have attendance recorded. Sundays with no one marked are left out entirely."),
                GlossaryEntry("Sundays recorded", "Sundays in this month with at least one attendance mark, out of all Sundays in the month."),
                GlossaryEntry("Attendance rate", "Average attendance per recorded Sunday, as a percentage of active members. 100% would mean everyone attended every recorded Sunday."),
                GlossaryEntry("Present", "People marked present on that Sunday."),
                GlossaryEntry("Absent", "Active members who were not marked present on that Sunday."),
                GlossaryEntry("First-timers / Visitors", "People marked present that Sunday whose profile carries the FT (First Timer) or VISIT (Visitor) check, in either profile position."),
                GlossaryEntry("Active", "Members of this profile counted as active (see “Active members”). Age-band rows use the primary profile only; FT/VISIT rows count members carrying that check anywhere, so rows can overlap."),
                GlossaryEntry("Attended", "How many different people of this profile were marked at least once this month."),
                GlossaryEntry("Attendances", "Every present mark for this profile this month, counted per Sunday."),
                GlossaryEntry("Share", "This profile's attendances as a percentage of the month's total attendances."),
                GlossaryEntry("Profile", "The member profile group: M, W, YA, KKB, KIDS by age band, plus FT (First Timer) and VISIT (Visitor) guest checks.")
            ),
            includeGlossary = spec.includeGlossary,
            locationLabel = locationLabel(spec)
        )
    }

    // ---------- sunday service ----------

    private fun sundayService(
        spec: ReportSpec,
        members: List<Person>,
        attendance: List<LegacyAttendance>,
        generatedAtMillis: Long
    ): ReportDocument {
        val sunday = spec.sunday ?: DateUtils.defaultSunday(spec.month) ?: spec.asOf
        val presentIds = presentIdsOn(attendance, sunday)
        val firstDays = firstAttendanceDays(attendance)
        val active = activeOn(members.filter { !it.isGuest }, sunday, firstDays)
        val presentPersons = active.filter { it.uuid in presentIds }.sortedWith(sheetOrder())
        val absentPersons = active.filter { it.uuid !in presentIds }.sortedWith(sheetOrder())
        // Guests present at Sunday service appear in guest tables (under FT/VISIT),
        // but never in member active/absent tables.
        val presentGuests = members.filter { it.isGuest && it.uuid in presentIds }.sortedWith(sheetOrder())
        val guestProfilePeople = presentPersons + presentGuests
        val ftPresent = guestProfilePeople.filter { it.hasProfile(Profile.FT) }
        val visitPresent = guestProfilePeople.filter { it.hasProfile(Profile.VISIT) }

        val profileRows = Profile.entries.map { profile ->
            val pActive = active.count { matchesProfile(it, profile) }
            val pPresent = presentPersons.count { matchesProfile(it, profile) }
            listOf(
                "${profile.code} — ${profile.title}",
                pActive.toString(),
                pPresent.toString(),
                (pActive - pPresent).coerceAtLeast(0).toString(),
                percent(pPresent, pActive)
            )
        } + listOf(
            listOf(
                "TOTAL", active.size.toString(), presentPersons.size.toString(),
                absentPersons.size.toString(), percent(presentPersons.size, active.size)
            )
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

        val lastAttended = { personUuid: String ->
            attendance.filter { it.personUuid == personUuid && it.dateEpochDay < sunday.toEpochDay() }
                .maxByOrNull { it.dateEpochDay }
                ?.let { DateUtils.formatShort(DateUtils.fromEpochDay(it.dateEpochDay)) }
                ?: "Never"
        }

        return ReportDocument(
            kind = spec.kind,
            title = ReportKind.SUNDAY_SERVICE.title,
            subtitle = "${DateUtils.formatDisplay(sunday)} · Location: ${locationLabel(spec)}",
            generatedAtMillis = generatedAtMillis,
            sections = listOf(
                KpiSection(
                    listOf(
                        Kpi("Active members", active.size.toString()),
                        Kpi("Present", presentPersons.size.toString()),
                        Kpi("Absent", absentPersons.size.toString()),
                        Kpi("Attendance rate", percent(presentPersons.size, active.size)),
                        Kpi("First-timers present", ftPresent.size.toString()),
                        Kpi("Visitors present", visitPresent.size.toString())
                    )
                ),
                TableSection(
                    title = "Attendance by profile",
                    headers = listOf("Profile", "Active", "Present", "Absent", "Attendance rate"),
                    rows = profileRows,
                    columnWeights = listOf(2.1f, 1f, 1f, 1f, 1.3f),
                    aligns = listOf(
                        CellAlign.LEFT, CellAlign.CENTER, CellAlign.CENTER,
                        CellAlign.CENTER, CellAlign.CENTER
                    )
                ),
                guestTable("First-timers present", ftPresent),
                guestTable("Visitors present", visitPresent),
                if (absentPersons.isEmpty()) {
                    ParagraphSection("Absent members: none — everyone active was present.")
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
            ),
            footnotes = listOf(
                "Active members are those created on or before this Sunday and not archived before it; a member with attendance recorded before their creation date (e.g. after a restore) counts from their first attended Sunday.",
                "FT/VISIT counts include members whose age profile is also counted in M/W/YA/KKB/KIDS, so profile rows can overlap."
            ),
            glossary = listOf(
                GlossaryEntry("Active members", "Non-guest members active on this Sunday: created on or before it (or already attending by then) and not archived before it."),
                GlossaryEntry("Present", "Active members marked present this Sunday. Guest-status people are listed separately below and never counted here."),
                GlossaryEntry("Absent", "Active members with no present mark this Sunday — the follow-up list at the bottom."),
                GlossaryEntry("Attendance rate", "Present members as a percentage of active members for this Sunday."),
                GlossaryEntry("First-timers present", "People marked present this Sunday carrying the FT (First Timer) check, including guest-status people."),
                GlossaryEntry("Visitors present", "People marked present this Sunday carrying the VISIT (Visitor) check, including guest-status people."),
                GlossaryEntry("Active", "Members of this profile active on this Sunday. Age-band rows use the primary profile only; FT/VISIT rows count members carrying that check anywhere, so rows can overlap."),
                GlossaryEntry("Rate", "Present as a percentage of active, for that profile row."),
                GlossaryEntry("Last attended", "The most recent Sunday before this one that the member was marked present, or “Never” if they have no earlier mark."),
                GlossaryEntry("Cellphone", "The member's phone number on file, shown for follow-up calls; “—” means none recorded.")
            ),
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
                GlossaryEntry("Persons listed", "Non-guest people matching this report's filters (profile filter and archived on/off), as of the date in the subtitle."),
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

        data class MonthStat(
            val month: YearMonth, val recorded: Int, val marks: Int,
            val avg: Double, val unique: Int, val rate: String
        )

        val stats = months.map { month ->
            val (_, monthEnd) = DateUtils.monthRange(month)
            val marks = attendance.count {
                YearMonth.from(DateUtils.fromEpochDay(it.dateEpochDay)) == month
            }
            val recorded = DateUtils.sundaysOf(month).count {
                presentIdsOn(attendance, it).isNotEmpty()
            }
            val unique = attendance
                .filter { YearMonth.from(DateUtils.fromEpochDay(it.dateEpochDay)) == month }
                .map { it.personUuid }.toSet().size
            val avg = if (recorded == 0) 0.0 else marks.toDouble() / recorded
            val rate = percent(avg.roundToInt(), activeOn(members, monthEnd, firstDays).size)
            MonthStat(month, recorded, marks, avg, unique, rate)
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
                    headers = listOf("Month", "Sundays recorded", "Attendances", "Avg / Sunday", "Unique people", "Attendance rate"),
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
                "Rate uses active members at each month end.",
                "Months with no recorded Sunday show “—” for the average."
            ),
            glossary = listOf(
                GlossaryEntry("Months covered", "How many months this trends report spans."),
                GlossaryEntry("Latest month avg", "Average attendance per recorded Sunday in the most recent month of the range."),
                GlossaryEntry("Best month", "The month with the highest average attendance per recorded Sunday, with that average."),
                GlossaryEntry("Lowest recorded month", "The month with the lowest average among months that have at least one recorded Sunday, with that average."),
                GlossaryEntry("Sundays recorded", "Sundays in that month with at least one attendance mark. Averages ignore Sundays with no marks."),
                GlossaryEntry("Attendances", "Every present mark that month, counted per Sunday: one person attending 4 Sundays counts 4 times."),
                GlossaryEntry("Avg / Sunday", "That month's attendances divided by its recorded Sundays; “—” when no Sunday was recorded."),
                GlossaryEntry("Unique people", "How many different people were marked at least once that month."),
                GlossaryEntry("Attendance rate", "Average per Sunday as a percentage of members active at that month end.")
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
        generatedAtMillis: Long
    ): ReportDocument {
        val asOf = spec.sunday ?: spec.asOf
        val recordedSundays = attendance
            .map { it.dateEpochDay }
            .toSet()
            .filter { it <= asOf.toEpochDay() }
            .sortedDescending()
        val presentByDate = recordedSundays.associateWith { day ->
            presentIdsOn(attendance, DateUtils.fromEpochDay(day))
        }
        val firstDays = firstAttendanceDays(attendance)

        val flagged = members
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
                val last = attendance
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
                GlossaryEntry("Missed in a row", "Consecutive recorded Sundays, counting backward from the as-of date, that the member was not marked present. Sundays before the member joined don't count, and an unrecorded Sunday is skipped rather than counted."),
                GlossaryEntry("Last attended", "The member's most recent present mark on or before the as-of date, or “Never” when they have none."),
                GlossaryEntry("Cellphone", "The member's phone number on file, for follow-up calls; “—” means none recorded.")
            ),
            includeGlossary = spec.includeGlossary,
            locationLabel = locationLabel(spec)
        )
    }
}
