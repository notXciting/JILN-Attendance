package ph.jiln.attendance.report

import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Member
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
        members: List<Member>,
        attendance: List<AttendanceRecord>,
        today: LocalDate = LocalDate.now(),
        generatedAtMillis: Long = System.currentTimeMillis()
    ): ReportDocument = when (spec.kind) {
        ReportKind.MONTHLY_SUMMARY -> monthlySummary(spec, members, attendance, generatedAtMillis)
        ReportKind.SUNDAY_SERVICE -> sundayService(spec, members, attendance, generatedAtMillis)
        ReportKind.ROSTER -> roster(spec, members, today, generatedAtMillis)
        ReportKind.TRENDS -> trends(spec, members, attendance, generatedAtMillis)
        ReportKind.FOLLOW_UP -> followUp(spec, members, attendance, generatedAtMillis)
    }

    // ---------- shared helpers ----------

    private fun startOfDayMillis(date: LocalDate): Long =
        date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun endOfDayMillis(date: LocalDate): Long =
        date.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() - 1

    internal fun isActiveOn(
        member: Member,
        date: LocalDate,
        firstAttendanceDay: Map<Long, Long> = emptyMap()
    ): Boolean {
        val archivedAt = member.archivedAt
        if (archivedAt != null && archivedAt < startOfDayMillis(date)) return false
        if (member.createdAt <= endOfDayMillis(date)) return true
        val first = firstAttendanceDay[member.id] ?: return false
        return first <= date.toEpochDay()
    }

    private fun presentIdsOn(attendance: List<AttendanceRecord>, date: LocalDate): Set<Long> =
        attendance.filter { it.dateEpochDay == date.toEpochDay() }.map { it.memberId }.toSet()

    private fun activeOn(
        members: List<Member>,
        date: LocalDate,
        firstAttendanceDay: Map<Long, Long> = emptyMap()
    ): List<Member> = members.filter { isActiveOn(it, date, firstAttendanceDay) }

    private fun firstAttendanceDays(attendance: List<AttendanceRecord>): Map<Long, Long> =
        attendance.groupBy { it.memberId }.mapValues { (_, records) ->
            records.minOf { it.dateEpochDay }
        }

    /** Earliest day a member counts as joined: creation, or first attendance if earlier. */
    private fun effectiveJoinedDay(member: Member, firstAttendanceDay: Map<Long, Long>): Long {
        val createdDay = java.time.Instant.ofEpochMilli(member.createdAt)
            .atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()
        val first = firstAttendanceDay[member.id]
        return if (first == null) createdDay else minOf(createdDay, first)
    }

    private fun sheetOrder(): Comparator<Member> =
        compareBy<Member> { it.profileEnum.ordinal }.thenBy { it.name.lowercase() }

    /**
     * Dual-check counting: age-band rows count the primary profile only,
     * while FT/VISIT rows count members carrying that check in either
     * position — so guest rows can overlap the age-band rows above them.
     */
    private fun matchesProfile(member: Member, profile: Profile): Boolean =
        if (profile.isGuest) member.hasProfile(profile) else member.profileEnum == profile

    private fun percent(part: Int, total: Int): String =
        if (total <= 0) "—" else "${(part * 100.0 / total).roundToInt()}%"

    private fun oneDecimal(value: Double): String = "%.1f".format(value)

    private fun shortMonth(month: YearMonth): String =
        month.format(java.time.format.DateTimeFormatter.ofPattern("MMM yyyy"))

    // ---------- monthly summary ----------

    private fun monthlySummary(
        spec: ReportSpec,
        members: List<Member>,
        attendance: List<AttendanceRecord>,
        generatedAtMillis: Long
    ): ReportDocument {
        val month = spec.month
        val (_, monthEnd) = DateUtils.monthRange(month)
        val sundays = DateUtils.sundaysOf(month)
        val firstDays = firstAttendanceDays(attendance)
        val activeAtEnd = activeOn(members, monthEnd, firstDays)
        val memberById = members.associateBy { it.id }

        val sundayRows = sundays.map { sunday ->
            val present = presentIdsOn(attendance, sunday)
            val presentMembers = present.mapNotNull { memberById[it] }
            val active = activeOn(members, sunday, firstDays).size
            val absent = (active - presentMembers.count { isActiveOn(it, sunday, firstDays) }).coerceAtLeast(0)
            listOf(
                DateUtils.formatSheetWeek(sunday),
                present.size.toString(),
                absent.toString(),
                presentMembers.count { it.hasProfile(Profile.FT) }.toString(),
                presentMembers.count { it.hasProfile(Profile.VISIT) }.toString(),
                percent(present.size, active)
            )
        }
        val takenSundays = sundays.count { presentIdsOn(attendance, it).isNotEmpty() }
        val monthMarks = attendance.filter {
            YearMonth.from(DateUtils.fromEpochDay(it.dateEpochDay)) == month
        }
        val uniqueAttendees = monthMarks.map { it.memberId }.toSet().size
        val totalMarks = monthMarks.size
        val avgPerSunday = if (takenSundays == 0) 0.0 else totalMarks.toDouble() / takenSundays

        val profileRows = Profile.entries.map { profile ->
            val active = activeAtEnd.count { matchesProfile(it, profile) }
            val attendedIds = monthMarks
                .mapNotNull { memberById[it.memberId] }
                .filter { matchesProfile(it, profile) }
                .map { it.id }.toSet()
            val marks = monthMarks.count { memberById[it.memberId]?.let { m -> matchesProfile(m, profile) } == true }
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
            subtitle = "For the Month of: ${DateUtils.formatMonthYear(month)}",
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
                    headers = listOf("Sunday", "Present", "Absent", "First-timers", "Visitors", "Rate"),
                    rows = sundayRows,
                    columnWeights = listOf(2.2f, 1f, 1f, 1.2f, 1.1f, 0.9f),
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
                    headers = listOf("Profile", "Active", "Attended", "Marks", "Share"),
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
            )
        )
    }

    // ---------- sunday service ----------

    private fun sundayService(
        spec: ReportSpec,
        members: List<Member>,
        attendance: List<AttendanceRecord>,
        generatedAtMillis: Long
    ): ReportDocument {
        val sunday = spec.sunday ?: DateUtils.defaultSunday(spec.month) ?: spec.asOf
        val presentIds = presentIdsOn(attendance, sunday)
        val firstDays = firstAttendanceDays(attendance)
        val active = activeOn(members, sunday, firstDays)
        val presentMembers = active.filter { it.id in presentIds }.sortedWith(sheetOrder())
        val absentMembers = active.filter { it.id !in presentIds }.sortedWith(sheetOrder())
        val ftPresent = presentMembers.filter { it.hasProfile(Profile.FT) }
        val visitPresent = presentMembers.filter { it.hasProfile(Profile.VISIT) }

        val profileRows = Profile.entries.map { profile ->
            val pActive = active.count { matchesProfile(it, profile) }
            val pPresent = presentMembers.count { matchesProfile(it, profile) }
            listOf(
                "${profile.code} — ${profile.title}",
                pActive.toString(),
                pPresent.toString(),
                (pActive - pPresent).coerceAtLeast(0).toString(),
                percent(pPresent, pActive)
            )
        } + listOf(
            listOf(
                "TOTAL", active.size.toString(), presentMembers.size.toString(),
                absentMembers.size.toString(), percent(presentMembers.size, active.size)
            )
        )

        fun guestTable(title: String, rows: List<Member>): ReportSection =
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

        val lastAttended = { memberId: Long ->
            attendance.filter { it.memberId == memberId && it.dateEpochDay < sunday.toEpochDay() }
                .maxByOrNull { it.dateEpochDay }
                ?.let { DateUtils.formatShort(DateUtils.fromEpochDay(it.dateEpochDay)) }
                ?: "Never"
        }

        return ReportDocument(
            kind = spec.kind,
            title = ReportKind.SUNDAY_SERVICE.title,
            subtitle = DateUtils.formatDisplay(sunday),
            generatedAtMillis = generatedAtMillis,
            sections = listOf(
                KpiSection(
                    listOf(
                        Kpi("Active members", active.size.toString()),
                        Kpi("Present", presentMembers.size.toString()),
                        Kpi("Absent", absentMembers.size.toString()),
                        Kpi("Attendance rate", percent(presentMembers.size, active.size)),
                        Kpi("First-timers present", ftPresent.size.toString()),
                        Kpi("Visitors present", visitPresent.size.toString())
                    )
                ),
                TableSection(
                    title = "Attendance by profile",
                    headers = listOf("Profile", "Active", "Present", "Absent", "Rate"),
                    rows = profileRows,
                    columnWeights = listOf(2.4f, 1f, 1f, 1f, 1f),
                    aligns = listOf(
                        CellAlign.LEFT, CellAlign.CENTER, CellAlign.CENTER,
                        CellAlign.CENTER, CellAlign.CENTER
                    )
                ),
                guestTable("First-timers present", ftPresent),
                guestTable("Visitors present", visitPresent),
                if (absentMembers.isEmpty()) {
                    ParagraphSection("Absent members: none — everyone active was present.")
                } else {
                    TableSection(
                        title = "Absent members (follow-up list)",
                        headers = listOf("Name", "Profile", "Cellphone", "Last attended"),
                        rows = absentMembers.map { member ->
                            listOf(
                                member.name,
                                member.profileDisplayCode,
                                member.phone.ifBlank { "—" },
                                lastAttended(member.id)
                            )
                        },
                        columnWeights = listOf(2f, 0.8f, 1.2f, 1.2f)
                    )
                }
            ),
            footnotes = listOf(
                "Active members are those created on or before this Sunday and not archived before it; a member with attendance recorded before their creation date (e.g. after a restore) counts from their first attended Sunday.",
                "FT/VISIT counts include members whose age profile is also counted in M/W/YA/KKB/KIDS, so profile rows can overlap."
            )
        )
    }

    // ---------- roster ----------

    private fun roster(
        spec: ReportSpec,
        members: List<Member>,
        today: LocalDate,
        generatedAtMillis: Long
    ): ReportDocument {
        val listed = members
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
                        Kpi("Members listed", listed.size.toString()),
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
            )
        )
    }

    // ---------- trends ----------

    private fun trends(
        spec: ReportSpec,
        members: List<Member>,
        attendance: List<AttendanceRecord>,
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
                .map { it.memberId }.toSet().size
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
            subtitle = "${DateUtils.formatMonthYear(months.first())} – ${DateUtils.formatMonthYear(months.last())}",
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
                    headers = listOf("Month", "Sundays recorded", "Marks", "Avg / Sunday", "Unique", "Rate"),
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
                    columnWeights = listOf(1.8f, 1.3f, 0.9f, 1.1f, 0.9f, 0.9f),
                    aligns = listOf(
                        CellAlign.LEFT, CellAlign.CENTER, CellAlign.CENTER,
                        CellAlign.CENTER, CellAlign.CENTER, CellAlign.CENTER
                    )
                )
            ),
            footnotes = listOf(
                "Rate uses active members at each month end.",
                "Months with no recorded Sunday show “—” for the average."
            )
        )
    }

    // ---------- follow-up ----------

    private fun followUp(
        spec: ReportSpec,
        members: List<Member>,
        attendance: List<AttendanceRecord>,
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
            .filter { !it.isArchived && isActiveOn(it, asOf, firstDays) }
            .map { member ->
                var streak = 0
                val joinedDay = effectiveJoinedDay(member, firstDays)
                for (day in recordedSundays) {
                    // Sundays before the member joined don't count.
                    if (day < joinedDay) break
                    if (member.id in presentByDate.getValue(day)) break
                    streak++
                }
                val last = attendance
                    .filter { it.memberId == member.id && it.dateEpochDay <= asOf.toEpochDay() }
                    .maxByOrNull { it.dateEpochDay }
                Triple(member, streak, last)
            }
            .filter { (_, streak, _) -> streak >= spec.absentThreshold.coerceAtLeast(1) }
            .sortedWith(compareByDescending<Triple<Member, Int, AttendanceRecord?>> { it.second }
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
            subtitle = "Absent for at least ${spec.absentThreshold} recorded Sundays in a row · As of ${DateUtils.formatDisplay(asOf)}",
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
                        title = "Members to follow up",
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
            )
        )
    }
}
