package ph.jiln.attendance.report

import ph.jiln.attendance.data.ContactLog
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.FollowUpKind
import ph.jiln.attendance.data.FollowUpStatus
import ph.jiln.attendance.data.FollowUpTask
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.GatheringType
import ph.jiln.attendance.data.InsightsEngine
import ph.jiln.attendance.data.LegacyAttendance
import ph.jiln.attendance.data.MemberAttendanceSummary
import ph.jiln.attendance.data.MemberMetrics
import ph.jiln.attendance.data.NewcomerCohort
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonQrToken
import ph.jiln.attendance.data.Profile
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.roundToInt

/**
 * Everything the insight-family reports read. [recorded] is the recorded
 * gathering list shared with the Pulse page (active gatherings with at least
 * one active attendance row); the other lists feed the care, quality, birthday,
 * gathering and yearbook reports.
 */
data class InsightReportInputs(
    val people: List<Person>,
    val recorded: List<MemberMetrics.RecordedGathering>,
    val gatherings: List<Gathering> = emptyList(),
    val types: List<GatheringType> = emptyList(),
    val tasks: List<FollowUpTask> = emptyList(),
    val contacts: List<ContactLog> = emptyList(),
    val qrTokens: List<PersonQrToken> = emptyList()
)

/**
 * Wave 2 report kinds built from the richer data model: first-timer
 * retention, per-member attendance summary, care status, birthdays,
 * data quality, gathering summary and the annual yearbook. Pure JVM logic
 * (no Android types) so every number is unit-testable; every report is a
 * plain [ReportDocument] so PDF, CSV and XLSX work without special cases.
 */
object InsightReports {

    /** The report kinds this builder answers (the rest stay on ReportBuilder). */
    val KINDS: Set<ReportKind> = setOf(
        ReportKind.FIRST_TIMER_RETENTION,
        ReportKind.MEMBER_ATTENDANCE_SUMMARY,
        ReportKind.CARE_STATUS,
        ReportKind.BIRTHDAY_CALENDAR,
        ReportKind.DATA_QUALITY,
        ReportKind.GATHERING_SUMMARY,
        ReportKind.ANNUAL_YEARBOOK
    )

    fun build(
        spec: ReportSpec,
        inputs: InsightReportInputs,
        today: LocalDate = LocalDate.now(),
        generatedAtMillis: Long = System.currentTimeMillis()
    ): ReportDocument = when (spec.kind) {
        ReportKind.FIRST_TIMER_RETENTION -> firstTimerRetention(spec, inputs, today, generatedAtMillis)
        ReportKind.MEMBER_ATTENDANCE_SUMMARY -> memberAttendanceSummary(spec, inputs, today, generatedAtMillis)
        ReportKind.CARE_STATUS -> careStatus(spec, inputs, today, generatedAtMillis)
        ReportKind.BIRTHDAY_CALENDAR -> birthdayCalendar(spec, inputs, today, generatedAtMillis)
        ReportKind.DATA_QUALITY -> dataQuality(spec, inputs, today, generatedAtMillis)
        ReportKind.GATHERING_SUMMARY -> gatheringSummary(spec, inputs, today, generatedAtMillis)
        ReportKind.ANNUAL_YEARBOOK -> annualYearbook(spec, inputs, today, generatedAtMillis)
        else -> throw IllegalArgumentException("${spec.kind} is built by ReportBuilder")
    }

    /**
     * Legacy inputs (people + date-only attendance) turned into an
     * [InsightReportInputs] so the classic [ReportBuilder.build] path can still
     * answer every kind: one synthetic gathering per recorded date.
     */
    fun legacyInputs(members: List<Person>, attendance: List<LegacyAttendance>): InsightReportInputs {
        val byDay = attendance.groupBy { it.dateEpochDay }
        val gatherings = byDay.keys.sorted().map { day ->
            Gathering(
                uuid = "legacy-$day",
                typeUuid = "",
                locationUuid = "",
                dateEpochDay = day,
                title = DateUtils.weeklyServiceTitle(DateUtils.fromEpochDay(day))
            )
        }
        val recorded = gatherings.map { g ->
            MemberMetrics.RecordedGathering(
                gathering = g,
                presentPersonUuids = byDay.getValue(g.dateEpochDay).map { it.personUuid }.toSet()
            )
        }
        return InsightReportInputs(people = members, recorded = recorded, gatherings = gatherings)
    }

    // ---------- shared helpers ----------

    /**
     * First-visit cohorts for the last [monthsBack] months (oldest first) - the
     * same math as InsightsEngine.cohorts but over a caller-chosen window.
     */
    private fun cohortsFor(
        today: LocalDate,
        recorded: List<MemberMetrics.RecordedGathering>,
        people: List<Person>,
        monthsBack: Int
    ): List<NewcomerCohort> {
        val end = YearMonth.from(today)
        val span = monthsBack.coerceIn(1, 24)
        val months = ((span - 1) downTo 0).map { end.minusMonths(it.toLong()) }
        val visitsByPerson = mutableMapOf<String, MutableList<Long>>()
        for (g in recorded) {
            for (uuid in g.presentPersonUuids) {
                visitsByPerson.getOrPut(uuid) { mutableListOf() }.add(g.dateEpochDay)
            }
        }
        val byUuid = people.associateBy { it.uuid }
        data class Row(var firstVisits: Int = 0, var returned: Int = 0, var twoPlus: Int = 0, var members: Int = 0)
        val rows = months.associateWith { Row() }
        for ((uuid, days) in visitsByPerson) {
            val person = byUuid[uuid] ?: continue
            val first = days.minOrNull() ?: continue
            val month = YearMonth.from(LocalDate.ofEpochDay(first))
            val row = rows[month] ?: continue
            row.firstVisits++
            if (days.size >= 2) row.twoPlus++
            if (days.any { it > first && it - first <= 30 }) row.returned++
            if (!person.isGuest) row.members++
        }
        return months.map { m ->
            val r = rows.getValue(m)
            NewcomerCohort(m, r.firstVisits, r.returned, r.twoPlus, r.members)
        }
    }

    private fun alive(inputs: InsightReportInputs): List<Person> =
        inputs.people.filter { it.deletedAt == null && it.mergedIntoUuid == null }

    private fun pct(part: Int, total: Int): String =
        if (total <= 0) "—" else "${(part * 100.0 / total).roundToInt()}%"

    private fun oneDecimal(value: Double): String = String.format(Locale.US, "%.1f", value)

    private fun shortMonth(month: YearMonth): String =
        month.format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.US))

    private fun epochDayOfMillis(millis: Long): Long =
        Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).toLocalDate().toEpochDay()

    private fun firstPresentDays(recorded: List<MemberMetrics.RecordedGathering>): Map<String, Long> {
        val out = mutableMapOf<String, Long>()
        for (g in recorded) {
            for (uuid in g.presentPersonUuids) {
                val existing = out[uuid]
                if (existing == null || g.dateEpochDay < existing) out[uuid] = g.dateEpochDay
            }
        }
        return out
    }

    private fun timeText(timeMinutes: Int?): String {
        if (timeMinutes == null) return "—"
        val h24 = (timeMinutes / 60) % 24
        val m = timeMinutes % 60
        val suffix = if (h24 < 12) "AM" else "PM"
        val h12 = when {
            h24 % 12 == 0 -> 12
            else -> h24 % 12
        }
        return "$h12:${m.toString().padStart(2, '0')} $suffix"
    }

    private fun locationLabel(spec: ReportSpec): String = ReportBuilder.locationLabel(spec)

    // ---------- 1. First-timer & retention ----------

    private fun firstTimerRetention(
        spec: ReportSpec,
        inputs: InsightReportInputs,
        today: LocalDate,
        generatedAtMillis: Long
    ): ReportDocument {
        val alive = alive(inputs)
        val recorded = inputs.recorded
        val monthsBack = spec.monthsBack.coerceIn(1, 24)
        val cohorts = cohortsFor(today, recorded, alive, monthsBack)
        val firstVisits = cohorts.sumOf { it.firstVisits }
        val returned = cohorts.sumOf { it.returnedWithin30 }
        val twoPlus = cohorts.sumOf { it.twoPlusVisits }
        val becameMembers = cohorts.sumOf { it.becameMember }
        val firstDayByPerson = firstPresentDays(recorded)
        val byUuid = alive.associateBy { it.uuid }

        val pendingWelcome = inputs.tasks
            .filter { it.deletedAt == null && it.statusEnum != FollowUpStatus.DONE }
            .filter { it.kindEnum == FollowUpKind.WELCOME || it.kindEnum == FollowUpKind.FIRST_TIMER }
            .mapNotNull { task -> byUuid[task.personUuid]?.let { task to it } }
            .distinctBy { it.first.personUuid }
            .sortedBy { it.first.createdAt }
        val welcomeRows = pendingWelcome.mapIndexed { index, (task, person) ->
            val firstDay = firstDayByPerson[person.uuid]
            val waitingDays = (today.toEpochDay() - epochDayOfMillis(task.createdAt)).coerceAtLeast(0)
            listOf(
                (index + 1).toString(),
                person.name,
                firstDay?.let { DateUtils.formatShort(LocalDate.ofEpochDay(it)) } ?: "—",
                person.profileDisplayCode,
                waitingDays.toString(),
                person.phone.ifBlank { "—" }
            )
        }

        val startMonth = cohorts.firstOrNull()?.month ?: YearMonth.from(today).minusMonths((monthsBack - 1).toLong())
        val endMonth = cohorts.lastOrNull()?.month ?: YearMonth.from(today)

        return ReportDocument(
            kind = spec.kind,
            title = ReportKind.FIRST_TIMER_RETENTION.title,
            subtitle = "${DateUtils.formatMonthYear(startMonth)} – ${DateUtils.formatMonthYear(endMonth)} · " +
                "People who came for the first time and what happened next · Location: ${locationLabel(spec)}",
            generatedAtMillis = generatedAtMillis,
            sections = listOfNotNull(
                KpiSection(
                    listOf(
                        Kpi("First visits", firstVisits.toString()),
                        Kpi("Returned within 30 days", if (firstVisits == 0) "—" else "$returned · ${pct(returned, firstVisits)}"),
                        Kpi("2+ visits", if (firstVisits == 0) "—" else "$twoPlus · ${pct(twoPlus, firstVisits)}"),
                        Kpi("Became members", if (firstVisits == 0) "—" else "$becameMembers · ${pct(becameMembers, firstVisits)}")
                    )
                ),
                if (firstVisits == 0) {
                    ParagraphSection("No first visits were recorded in ${DateUtils.formatMonthYear(startMonth)} – ${DateUtils.formatMonthYear(endMonth)} yet.")
                } else {
                    ChartSection(
                        title = "First visits by month",
                        labels = cohorts.map { it.month.format(DateTimeFormatter.ofPattern("MMM yy", Locale.US)) },
                        values = cohorts.map { it.firstVisits.toDouble() }
                    )
                },
                TableSection(
                    title = "Cohort by first-visit month",
                    headers = listOf("Month", "First visits", "Returned ≤30 days", "2+ visits", "Became members", "Returned %"),
                    rows = cohorts.map { c ->
                        listOf(
                            DateUtils.formatMonthYear(c.month),
                            c.firstVisits.toString(),
                            c.returnedWithin30.toString(),
                            c.twoPlusVisits.toString(),
                            c.becameMember.toString(),
                            pct(c.returnedWithin30, c.firstVisits)
                        )
                    },
                    columnWeights = listOf(1.35f, 0.9f, 1.15f, 0.85f, 1.2f, 0.95f),
                    aligns = listOf(CellAlign.LEFT) + List(5) { CellAlign.CENTER }
                ),
                if (welcomeRows.isEmpty()) {
                    ParagraphSection("No first-timers or new guests are waiting for a welcome visit.")
                } else {
                    TableSection(
                        title = "Awaiting a welcome visit",
                        headers = listOf("No.", "Name", "First visit", "Profile", "Days waiting", "Cellphone"),
                        rows = welcomeRows,
                        columnWeights = listOf(0.5f, 2.1f, 1.05f, 0.8f, 0.85f, 1.25f),
                        aligns = listOf(
                            CellAlign.CENTER, CellAlign.LEFT, CellAlign.CENTER,
                            CellAlign.CENTER, CellAlign.CENTER, CellAlign.LEFT
                        )
                    )
                }
            ),
            footnotes = listOf(
                "A first visit is the earliest recorded service a person was marked present at. " +
                    "A cohort is everyone whose first visit fell in that month."
            ),
            glossary = listOf(
                GlossaryEntry("First visits", "How many people had their very first recorded attendance in these months."),
                GlossaryEntry("Returned within 30 days", "Of those first visits, how many came back at least once within 30 days of the first visit, and that share of all first visits."),
                GlossaryEntry("2+ visits", "How many of those people have attended at least twice in total, and that share of all first visits."),
                GlossaryEntry("Became members", "How many of those first-timers are members today (no longer guest status), and that share of all first visits."),
                GlossaryEntry("Cohort by first-visit month", "People grouped by the month of their first recorded attendance; each row follows that group forward."),
                GlossaryEntry("Returned %", "Returned within 30 days divided by first visits in that month; “—” when the month had none."),
                GlossaryEntry("Days waiting", "Days since the welcome follow-up task was opened for this person."),
                GlossaryEntry("First visit", "The date of the earliest recorded service a person was marked present at.")
            ),
            includeGlossary = spec.includeGlossary,
            locationLabel = locationLabel(spec)
        )
    }

    // ---------- 2. Member attendance summary ----------

    private fun memberAttendanceSummary(
        spec: ReportSpec,
        inputs: InsightReportInputs,
        today: LocalDate,
        generatedAtMillis: Long
    ): ReportDocument {
        val monthsBack = spec.monthsBack.coerceIn(1, 24)
        val endMonth = YearMonth.from(today)
        val startMonth = endMonth.minusMonths((monthsBack - 1).toLong())
        val startDay = startMonth.atDay(1).toEpochDay()
        val endDay = today.toEpochDay()
        val recordedInWindow = inputs.recorded.filter { it.dateEpochDay in startDay..endDay }
        val profileFilter = spec.profileFilter

        val scoped = alive(inputs)
            .filter { spec.includeGuests || !it.isGuest }
            .filter { spec.includeArchived || !it.isArchived }
            .filter { profileFilter == null || it.hasProfile(profileFilter) }

        data class Row(val person: Person, val summary: MemberAttendanceSummary)

        val rows = scoped
            .map { Row(it, MemberMetrics.forPerson(it, recordedInWindow)) }
            .sortedWith(
                compareByDescending<Row> { it.summary.ratePercent ?: -1 }
                    .thenByDescending { it.summary.attendedCount }
                    .thenBy { it.person.name.lowercase() }
            )

        val attended = rows.sumOf { it.summary.attendedCount }
        val possible = rows.sumOf { it.summary.possibleCount }
        val perfect = rows.count { it.summary.possibleCount > 0 && it.summary.attendedCount == it.summary.possibleCount }

        val tableRows = rows.map { row ->
            val s = row.summary
            listOf(
                row.person.name,
                row.person.profileDisplayCode,
                s.attendedCount.toString(),
                s.possibleCount.toString(),
                s.ratePercent?.let { "$it%" } ?: "—",
                s.currentStreak.toString(),
                s.longestStreak.toString(),
                s.lastAttendedEpochDay?.let { DateUtils.formatShort(LocalDate.ofEpochDay(it)) } ?: "Never"
            )
        }

        val scopeText = buildString {
            append(if (profileFilter != null) "${profileFilter.code} — ${profileFilter.title}" else "All profiles")
            append(if (spec.includeGuests) " · guests included" else " · members only")
            if (spec.includeArchived) append(" · archived included")
        }

        return ReportDocument(
            kind = spec.kind,
            title = ReportKind.MEMBER_ATTENDANCE_SUMMARY.title,
            subtitle = "${DateUtils.formatMonthYear(startMonth)} – ${DateUtils.formatMonthYear(endMonth)} · $scopeText · Location: ${locationLabel(spec)}",
            generatedAtMillis = generatedAtMillis,
            sections = listOf(
                KpiSection(
                    listOf(
                        Kpi("People listed", rows.size.toString()),
                        Kpi("Services in range", recordedInWindow.size.toString()),
                        Kpi("Average attendance rate", pct(attended, possible)),
                        Kpi("Perfect attendance", perfect.toString())
                    )
                ),
                if (rows.isEmpty()) {
                    ParagraphSection("No people match these filters.")
                } else {
                    TableSection(
                        title = "Each person, ${startMonth.format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.US))} – ${endMonth.format(DateTimeFormatter.ofPattern("MMM yyyy", Locale.US))}",
                        headers = listOf("Name", "Profile", "Attended", "Possible", "Rate", "Streak", "Longest", "Last attended"),
                        rows = tableRows,
                        columnWeights = listOf(2.1f, 0.8f, 0.8f, 0.8f, 0.65f, 0.7f, 0.75f, 1.15f),
                        aligns = listOf(
                            CellAlign.LEFT, CellAlign.CENTER, CellAlign.CENTER, CellAlign.CENTER,
                            CellAlign.CENTER, CellAlign.CENTER, CellAlign.CENTER, CellAlign.CENTER
                        )
                    )
                }
            ),
            footnotes = listOf(
                "Only recorded services with attendance taken in this range count."
            ),
            glossary = listOf(
                GlossaryEntry("People listed", "Everyone in the chosen scope (profile filter, guests, archived) that this summary lists."),
                GlossaryEntry("Services in range", "Recorded services in the chosen months at this location."),
                GlossaryEntry("Average attendance rate", "Total attended divided by total possible across everyone listed — one overall percentage."),
                GlossaryEntry("Perfect attendance", "People who attended every service they were expected at in this range (possible above zero)."),
                GlossaryEntry("Attended", "Services in the range where this person was marked present."),
                GlossaryEntry("Possible", "Services in the range this person was expected at since joining: recorded services after their first day."),
                GlossaryEntry("Rate", "Attended divided by possible for this person; “—” when there was nothing to expect yet."),
                GlossaryEntry("Streak", "How many consecutive recorded services this person attended, ending with the latest one."),
                GlossaryEntry("Longest", "The person's longest run of consecutive attended services in this range."),
                GlossaryEntry("Last attended", "The most recent recorded service this person attended in the range, or “Never”.")
            ),
            includeGlossary = spec.includeGlossary,
            locationLabel = locationLabel(spec)
        )
    }

    // ---------- 3. Care & follow-up status ----------

    private fun careStatus(
        spec: ReportSpec,
        inputs: InsightReportInputs,
        today: LocalDate,
        generatedAtMillis: Long
    ): ReportDocument {
        val tasks = inputs.tasks.filter { it.deletedAt == null }
        val contacts = inputs.contacts.filter { it.deletedAt == null }
        val byUuid = alive(inputs).associateBy { it.uuid }
        val todayDay = today.toEpochDay()
        val open = tasks.filter { it.statusEnum == FollowUpStatus.OPEN }
        val snoozed = tasks.filter { it.statusEnum == FollowUpStatus.SNOOZED }
        val done = tasks.filter { it.statusEnum == FollowUpStatus.DONE }
        val overdue = open.count { it.dueEpochDay != null && it.dueEpochDay < todayDay }
        val weekStart = today.minusDays(6).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val weekEnd = today.plusDays(1).atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() - 1
        val contactsThisWeek = contacts.count { it.at in weekStart..weekEnd }

        val pending = (open + snoozed)
            .sortedWith(compareBy<FollowUpTask>({ it.createdAt }, { it.personUuid }))
        val pendingRows = pending.mapIndexed { index, task ->
            val person = byUuid[task.personUuid]
            val due = task.dueEpochDay?.let { DateUtils.formatShort(LocalDate.ofEpochDay(it)) } ?: "—"
            val daysOpen = (todayDay - epochDayOfMillis(task.createdAt)).coerceAtLeast(0)
            listOf(
                (index + 1).toString(),
                person?.name ?: "(removed person)",
                task.kindEnum.label,
                task.statusEnum.label,
                due,
                daysOpen.toString(),
                task.assignedTo.ifBlank { "—" }
            )
        }

        val byMethod = contacts.groupBy { it.methodEnum }
            .map { (method, logs) ->
                Triple(
                    method.label,
                    logs.size,
                    logs.map { it.personUuid }.toSet().size
                )
            }
            .sortedByDescending { it.second }
        val methodRows = byMethod.map { (label, count, people) ->
            listOf(label, count.toString(), people.toString(), pct(count, contacts.size))
        }

        val recentRows = contacts.sortedWith(compareByDescending<ContactLog> { it.at })
            .take(25)
            .map { log ->
                listOf(
                    DateUtils.formatShort(Instant.ofEpochMilli(log.at).atZone(ZoneId.systemDefault()).toLocalDate()),
                    byUuid[log.personUuid]?.name ?: "(removed person)",
                    log.methodEnum.label,
                    log.summary.ifBlank { "—" },
                    log.nextStep.ifBlank { "—" }
                )
            }

        return ReportDocument(
            kind = spec.kind,
            title = ReportKind.CARE_STATUS.title,
            subtitle = "As of ${DateUtils.formatDisplay(today)} · Follow-up tasks and contact log · Location: ${locationLabel(spec)}",
            generatedAtMillis = generatedAtMillis,
            sections = listOfNotNull(
                KpiSection(
                    listOf(
                        Kpi("Open tasks", open.size.toString().let { if (overdue > 0) "$it · $overdue overdue" else it }),
                        Kpi("Snoozed", snoozed.size.toString()),
                        Kpi("Done", done.size.toString()),
                        Kpi("Contacts this week", contactsThisWeek.toString()),
                        Kpi("Total contacts", contacts.size.toString())
                    )
                ),
                if (pendingRows.isEmpty()) {
                    ParagraphSection("No open or snoozed follow-up tasks.")
                } else {
                    TableSection(
                        title = "Open and snoozed tasks, oldest first",
                        headers = listOf("No.", "Name", "Kind", "Status", "Due", "Days open", "Assigned to"),
                        rows = pendingRows,
                        columnWeights = listOf(0.5f, 1.9f, 0.9f, 0.85f, 0.95f, 0.75f, 1.15f),
                        aligns = listOf(
                            CellAlign.CENTER, CellAlign.LEFT, CellAlign.LEFT, CellAlign.CENTER,
                            CellAlign.CENTER, CellAlign.CENTER, CellAlign.LEFT
                        )
                    )
                },
                if (methodRows.isEmpty()) {
                    ParagraphSection("No contact attempts have been logged yet.")
                } else {
                    TableSection(
                        title = "Contact log by method",
                        headers = listOf("Method", "Contacts", "People", "Share"),
                        rows = methodRows,
                        columnWeights = listOf(1.4f, 1f, 1f, 1f),
                        aligns = listOf(CellAlign.LEFT, CellAlign.CENTER, CellAlign.CENTER, CellAlign.CENTER)
                    )
                },
                if (recentRows.isNotEmpty()) {
                    TableSection(
                        title = "Recent contact attempts",
                        headers = listOf("Date", "Name", "Method", "Summary", "Next step"),
                        rows = recentRows,
                        columnWeights = listOf(0.85f, 1.5f, 0.7f, 1.7f, 1.5f),
                        aligns = listOf(CellAlign.CENTER, CellAlign.LEFT, CellAlign.CENTER, CellAlign.LEFT, CellAlign.LEFT)
                    )
                } else null
            ),
            footnotes = listOf(
                if (contacts.size > 25) "Recent contact attempts shows the 25 latest of ${contacts.size}." else ""
            ).filter { it.isNotBlank() },
            glossary = listOf(
                GlossaryEntry("Open tasks", "Follow-up tasks not yet snoozed or done; “overdue” counts the ones whose due date has passed."),
                GlossaryEntry("Snoozed", "Tasks set aside until a later date; they come back when the date arrives."),
                GlossaryEntry("Done", "Tasks closed — automatically when the reason went away, or by a shepherd."),
                GlossaryEntry("Contacts this week", "Contact attempts logged in the last 7 days, counting today."),
                GlossaryEntry("Total contacts", "Every contact attempt in the contact log."),
                GlossaryEntry("Kind", "What the task is for: Welcome, First timer, Returning guest, Absent, Birthday, Milestone or Custom."),
                GlossaryEntry("Days open", "Days since the task was opened."),
                GlossaryEntry("Assigned to", "Who the task is assigned to, when anyone was named."),
                GlossaryEntry("Contacts", "Contact attempts logged with this method."),
                GlossaryEntry("People", "Different people contacted with this method."),
                GlossaryEntry("Share", "This method's share of all contact attempts."),
                GlossaryEntry("Summary", "What the shepherd noted about the contact attempt."),
                GlossaryEntry("Next step", "What to do next, as noted on the contact attempt.")
            ),
            includeGlossary = spec.includeGlossary,
            locationLabel = locationLabel(spec)
        )
    }

    // ---------- 4. Birthday & milestone calendar ----------

    private fun birthdayCalendar(
        spec: ReportSpec,
        inputs: InsightReportInputs,
        today: LocalDate,
        generatedAtMillis: Long
    ): ReportDocument {
        val month = spec.month
        val scoped = alive(inputs)
            .filter { !it.isArchived }
            .filter { spec.includeGuests || !it.isGuest }

        data class Birthday(val person: Person, val day: LocalDate, val turns: Int)
        val birthdays = scoped.mapNotNull { person ->
            val birthDay = person.birthdateEpochDay ?: return@mapNotNull null
            val birth = LocalDate.ofEpochDay(birthDay)
            if (birth.monthValue != month.monthValue) return@mapNotNull null
            val day = month.atDay(birth.dayOfMonth.coerceAtMost(month.lengthOfMonth()))
            // The age they turn on that birthday: a Feb 29 birthday turns
            // year - birth.year even when the day is shown on Feb 28.
            Birthday(person, day, (month.year - birth.year).coerceAtLeast(0))
        }.sortedWith(compareBy({ it.day.dayOfMonth }, { it.person.name.lowercase() }))

        // "In the next 7 days" looks at every scoped birthday's next
        // occurrence from today, not only the report month's list, so a
        // birthday in the following month still counts inside the window.
        val weekEnd = today.plusDays(6)
        fun birthdayIn(year: Int, birth: LocalDate): LocalDate =
            LocalDate.of(year, birth.monthValue, birth.dayOfMonth.coerceAtMost(YearMonth.of(year, birth.monthValue).lengthOfMonth()))
        val inNextWeek = scoped.count { person ->
            val birthDay = person.birthdateEpochDay ?: return@count false
            val birth = LocalDate.ofEpochDay(birthDay)
            val thisYear = birthdayIn(today.year, birth)
            val occurrence = if (thisYear.isBefore(today)) birthdayIn(today.year + 1, birth) else thisYear
            !occurrence.isBefore(today) && !occurrence.isAfter(weekEnd)
        }

        data class Anniversary(val person: Person, val joined: LocalDate, val years: Int)
        val anniversaries = scoped.mapNotNull { person ->
            if (person.isGuest || person.createdAt <= 0L) return@mapNotNull null
            val joined = Instant.ofEpochMilli(person.createdAt).atZone(ZoneId.systemDefault()).toLocalDate()
            if (joined.year >= month.year) return@mapNotNull null
            if (joined.monthValue != month.monthValue) return@mapNotNull null
            val years = month.year - joined.year
            Anniversary(person, joined, years)
        }.sortedWith(compareBy({ it.joined.dayOfMonth }, { it.person.name.lowercase() }))

        val birthdayRows = birthdays.mapIndexed { index, b ->
            listOf(
                (index + 1).toString(),
                DateUtils.formatShort(b.day),
                DateUtils.dayName(b.day.dayOfWeek),
                b.person.name,
                b.turns.toString(),
                b.person.profileDisplayCode,
                b.person.phone.ifBlank { "—" }
            )
        }
        val anniversaryRows = anniversaries.mapIndexed { index, a ->
            listOf(
                (index + 1).toString(),
                DateUtils.formatShort(month.atDay(a.joined.dayOfMonth.coerceAtMost(month.lengthOfMonth()))),
                a.person.name,
                DateUtils.formatShort(a.joined),
                a.years.toString()
            )
        }

        return ReportDocument(
            kind = spec.kind,
            title = ReportKind.BIRTHDAY_CALENDAR.title,
            subtitle = "${DateUtils.formatMonthYear(month)} · Birthdays and joining anniversaries · Location: ${locationLabel(spec)}",
            generatedAtMillis = generatedAtMillis,
            sections = listOfNotNull(
                KpiSection(
                    listOf(
                        Kpi("Birthdays this month", birthdays.size.toString()),
                        Kpi("In the next 7 days", inNextWeek.toString()),
                        Kpi("Joining anniversaries", anniversaries.size.toString())
                    )
                ),
                if (birthdayRows.isEmpty()) {
                    ParagraphSection("No birthdays recorded in ${DateUtils.formatMonthYear(month)}.")
                } else {
                    TableSection(
                        title = "Birthdays in ${DateUtils.formatMonthYear(month)}",
                        headers = listOf("No.", "Date", "Day", "Name", "Turns", "Profile", "Cellphone"),
                        rows = birthdayRows,
                        columnWeights = listOf(0.5f, 0.85f, 0.9f, 1.9f, 0.6f, 0.8f, 1.25f),
                        aligns = listOf(
                            CellAlign.CENTER, CellAlign.CENTER, CellAlign.CENTER, CellAlign.LEFT,
                            CellAlign.CENTER, CellAlign.CENTER, CellAlign.LEFT
                        )
                    )
                },
                if (anniversaryRows.isNotEmpty()) {
                    TableSection(
                        title = "Joined in ${DateUtils.formatMonthYear(month)}",
                        headers = listOf("No.", "Date", "Name", "Joined", "Years"),
                        rows = anniversaryRows,
                        columnWeights = listOf(0.5f, 0.9f, 2.2f, 1.1f, 0.7f),
                        aligns = listOf(CellAlign.CENTER, CellAlign.CENTER, CellAlign.LEFT, CellAlign.CENTER, CellAlign.CENTER)
                    )
                } else null
            ),
            footnotes = listOf(
                "Birthdays come from each person's recorded birthdate; people without one are not listed. " +
                    "“In the next 7 days” counts dates from today through ${DateUtils.formatShort(weekEnd)}."
            ),
            glossary = listOf(
                GlossaryEntry("Birthdays this month", "People with a recorded birthdate in this month."),
                GlossaryEntry("In the next 7 days", "Birthdays falling between today and today plus 6 days."),
                GlossaryEntry("Joining anniversaries", "Members whose record was created in this month in an earlier year."),
                GlossaryEntry("Turns", "The age the person turns on that birthday."),
                GlossaryEntry("Joined", "The date the person's record was created in the app."),
                GlossaryEntry("Years", "Years since the person joined, counting this anniversary.")
            ),
            includeGlossary = spec.includeGlossary,
            locationLabel = locationLabel(spec)
        )
    }

    // ---------- 5. Data quality ----------

    private fun dataQuality(
        spec: ReportSpec,
        inputs: InsightReportInputs,
        today: LocalDate,
        generatedAtMillis: Long
    ): ReportDocument {
        val all = alive(inputs)
        val activeMembers = all.filter { !it.isGuest && !it.isArchived }
        val nowMillis = generatedAtMillis
        val activeQrOwners = inputs.qrTokens
            .filter { it.deletedAt == null && (it.expiresAt == null || it.expiresAt > nowMillis) }
            .map { it.personUuid }
            .toSet()

        // [key] identifies who the finding is about (a person's uuid, or a
        // group's phone/name), so two people with the same name stay two
        // findings and the totals below always add up.
        data class Finding(val check: String, val name: String, val detail: String, val key: String)

        val findings = mutableListOf<Finding>()

        for (p in activeMembers) {
            if (p.phone.isBlank()) findings += Finding("Missing phone", p.name, p.profileDisplayCode, "person:${p.uuid}")
        }
        for (p in activeMembers) {
            if (p.birthdateEpochDay == null && p.manualAge == null) {
                findings += Finding("Missing birthdate", p.name, p.profileDisplayCode, "person:${p.uuid}")
            }
        }
        for (p in activeMembers) {
            if (p.uuid !in activeQrOwners) findings += Finding("Active member without QR", p.name, p.profileDisplayCode, "person:${p.uuid}")
        }

        // The same phone on more than one person often means a duplicate record.
        val byPhone = all
            .filter { it.phone.filter(Char::isDigit).length >= 7 }
            .groupBy { it.phone.filter(Char::isDigit) }
            .values.filter { it.size > 1 }
        for (group in byPhone.sortedBy { it.first().name.lowercase() }) {
            val names = group.joinToString(", ") { it.name }
            findings += Finding("Same phone on several people", names, group.first().phone, "phone:${group.first().phone.filter(Char::isDigit)}")
        }

        // The same name (ignoring case and spacing) on more than one person.
        val byName = all
            .groupBy { it.name.trim().lowercase().replace(Regex("\\s+"), " ") }
            .values.filter { it.size > 1 }
        for (group in byName.sortedBy { it.first().name.lowercase() }) {
            val names = group.joinToString(", ") { it.name }
            findings += Finding("Same name on several people", names, "${group.size} records", "name:" + group.first().name.trim().lowercase().replace(Regex("\\s+"), " "))
        }

        // Guests who keep coming back are candidates to become members.
        val guestVisits = mutableMapOf<String, Int>()
        for (g in inputs.recorded) for (uuid in g.presentPersonUuids) guestVisits[uuid] = (guestVisits[uuid] ?: 0) + 1
        for (p in all.filter { it.isGuest && !it.isArchived }) {
            val visits = guestVisits[p.uuid] ?: 0
            if (visits >= 3) findings += Finding("Guest with 3+ visits", p.name, "$visits visits", "person:${p.uuid}")
        }

        val checks = listOf(
            "Missing phone" to "Add a cellphone so follow-up is possible.",
            "Missing birthdate" to "Add a birthdate (or age) for the birthday list.",
            "Active member without QR" to "Print a QR ID card from the member's page.",
            "Same phone on several people" to "Check whether these are the same person and merge.",
            "Same name on several people" to "Check whether these are the same person and merge.",
            "Guest with 3+ visits" to "Consider promoting a returning guest to member."
        )
        val checkRows = checks.map { (check, action) ->
            listOf(check, findings.count { it.check == check }.toString(), action)
        }

        // One entry per check and person (or group), never per name.
        val combined = findings.groupBy { it.check + "|" + it.key }
            .values.map { it.first() }
        val peopleAffected = findings.map { it.key }.distinct().size
        val limit = 80
        val reviewRows = combined.take(limit).map { f ->
            listOf(f.check, f.name, f.detail)
        }

        return ReportDocument(
            kind = spec.kind,
            title = ReportKind.DATA_QUALITY.title,
            subtitle = "As of ${DateUtils.formatDisplay(today)} · Records worth a look · Location: ${locationLabel(spec)}",
            generatedAtMillis = generatedAtMillis,
            sections = listOfNotNull(
                KpiSection(
                    listOf(
                        Kpi("Checks run", checks.size.toString()),
                        Kpi("Findings", combined.size.toString()),
                        Kpi("Entries needing review", peopleAffected.toString())
                    )
                ),
                TableSection(
                    title = "Checks",
                    headers = listOf("Check", "Found", "What to do"),
                    rows = checkRows,
                    columnWeights = listOf(1.9f, 0.65f, 2.5f),
                    aligns = listOf(CellAlign.LEFT, CellAlign.CENTER, CellAlign.LEFT)
                ),
                if (reviewRows.isEmpty()) {
                    ParagraphSection("Everything checked looks complete. Nothing needs review.")
                } else {
                    TableSection(
                        title = "Entries to review",
                        headers = listOf("Check", "Name", "Detail"),
                        rows = reviewRows,
                        columnWeights = listOf(1.6f, 2.2f, 1.3f),
                        aligns = listOf(CellAlign.LEFT, CellAlign.LEFT, CellAlign.LEFT)
                    )
                }
            ),
            footnotes = listOf(
                if (combined.size > limit) "Showing the first $limit of ${combined.size} entries." else ""
            ).filter { it.isNotBlank() },
            glossary = listOf(
                GlossaryEntry("Checks run", "How many record checks this report performs."),
                GlossaryEntry("Findings", "How many entries came up, counting one finding per check and entry."),
                GlossaryEntry("Entries needing review", "How many individual people or groups have at least one finding."),
                GlossaryEntry("Missing phone", "Active members with no cellphone saved."),
                GlossaryEntry("Missing birthdate", "Active members with neither a birthdate nor a saved age."),
                GlossaryEntry("Active member without QR", "Active members who have no usable QR ID token (missing or expired)."),
                GlossaryEntry("Same phone on several people", "More than one person record shares the same phone number."),
                GlossaryEntry("Same name on several people", "More than one person record has the same name."),
                GlossaryEntry("Guest with 3+ visits", "Guests who have been marked present at three or more recorded services.")
            ),
            includeGlossary = spec.includeGlossary,
            locationLabel = locationLabel(spec)
        )
    }

    // ---------- 6. Gathering & service summary ----------

    private fun gatheringSummary(
        spec: ReportSpec,
        inputs: InsightReportInputs,
        today: LocalDate,
        generatedAtMillis: Long
    ): ReportDocument {
        val month = spec.month
        val startDay = month.atDay(1).toEpochDay()
        val endDay = month.atEndOfMonth().toEpochDay()
        val typeFilter = spec.gatheringTypeUuids?.takeIf { it.isNotEmpty() }
        val typeNames = inputs.types.associate { it.uuid to it.name }
        val alive = alive(inputs)
        val byUuid = alive.associateBy { it.uuid }
        val memberScope = alive.filter { !it.isGuest }
        val firstDay = firstPresentDays(inputs.recorded)
        val recordedByUuid = inputs.recorded.associateBy { it.uuid }

        val inMonth = inputs.gatherings
            .filter { it.deletedAt == null && it.dateEpochDay in startDay..endDay }
            .filter { typeFilter == null || it.typeUuid in typeFilter }
            .sortedWith(compareBy({ it.dateEpochDay }, { it.timeMinutes ?: Int.MAX_VALUE }, { it.title.lowercase() }))
        val listed = inMonth.filter { it.uuid in recordedByUuid }
        val withoutAttendance = inMonth.size - listed.size

        data class Row(
            val gathering: Gathering,
            val presentMembers: Int,
            val guests: Int,
            val walkIns: Int,
            val firstTimers: Int,
            val rate: String
        )

        val rows = listed.map { g ->
            val rec = recordedByUuid.getValue(g.uuid)
            val presentUuids = rec.presentPersonUuids
            val memberPresent = presentUuids.count { byUuid[it]?.isGuest == false }
            val guestPresent = presentUuids.count { byUuid[it]?.isGuest == true }
            val date = LocalDate.ofEpochDay(g.dateEpochDay)
            val active = memberScope.count {
                it.uuid in presentUuids || ReportBuilder.isActiveOn(it, date, firstDay)
            }
            val firstTimers = presentUuids.count { firstDay[it] == g.dateEpochDay }
            Row(
                gathering = g,
                presentMembers = memberPresent,
                guests = guestPresent,
                walkIns = g.walkInCount.coerceAtLeast(0),
                firstTimers = firstTimers,
                rate = pct(memberPresent, active)
            )
        }

        val totalPresent = rows.sumOf { it.presentMembers }
        val totalGuests = rows.sumOf { it.guests }
        val totalWalkIns = rows.sumOf { it.walkIns }
        val best = rows.maxByOrNull { it.presentMembers }

        val tableRows = rows.map { r ->
            val g = r.gathering
            listOf(
                DateUtils.formatShort(LocalDate.ofEpochDay(g.dateEpochDay)),
                g.title,
                typeNames[g.typeUuid] ?: "—",
                timeText(g.timeMinutes),
                r.presentMembers.toString(),
                r.guests.toString(),
                r.walkIns.toString(),
                r.firstTimers.toString(),
                r.rate,
                g.notes.trim().ifBlank { "—" }
            )
        }

        val scopeText = if (typeFilter == null) "All gathering types" else
            typeFilter.mapNotNull { typeNames[it] }.joinToString(", ").ifBlank { "Selected types" }

        return ReportDocument(
            kind = spec.kind,
            title = ReportKind.GATHERING_SUMMARY.title,
            subtitle = "${DateUtils.formatMonthYear(month)} · $scopeText · Location: ${locationLabel(spec)}",
            generatedAtMillis = generatedAtMillis,
            sections = listOfNotNull(
                KpiSection(
                    listOf(
                        Kpi("Gatherings recorded", rows.size.toString()),
                        Kpi("Total present", totalPresent.toString()),
                        Kpi("Average present", if (rows.isEmpty()) "—" else oneDecimal(totalPresent.toDouble() / rows.size)),
                        Kpi("Best attended", best?.let { "${DateUtils.formatShort(LocalDate.ofEpochDay(it.gathering.dateEpochDay))} · ${it.presentMembers}" } ?: "—"),
                        Kpi("Guests and walk-ins", (totalGuests + totalWalkIns).toString())
                    )
                ),
                if (tableRows.isEmpty()) {
                    ParagraphSection("No gatherings with recorded attendance in ${DateUtils.formatMonthYear(month)}.")
                } else {
                    TableSection(
                        title = "Gatherings in ${DateUtils.formatMonthYear(month)}",
                        headers = listOf("Date", "Title", "Type", "Time", "Present", "Guests", "Walk-ins", "First-timers", "Rate", "Notes"),
                        rows = tableRows,
                        columnWeights = listOf(0.8f, 1.5f, 1.0f, 0.8f, 0.6f, 0.6f, 0.65f, 0.8f, 0.6f, 1.6f),
                        aligns = listOf(
                            CellAlign.CENTER, CellAlign.LEFT, CellAlign.LEFT, CellAlign.CENTER,
                            CellAlign.CENTER, CellAlign.CENTER, CellAlign.CENTER, CellAlign.CENTER,
                            CellAlign.CENTER, CellAlign.LEFT
                        )
                    )
                }
            ),
            footnotes = listOf(
                if (withoutAttendance > 0)
                    "$withoutAttendance gathering${if (withoutAttendance == 1) "" else "s"} this month had no attendance recorded and is not listed."
                else "",
                "Rate is Present members divided by the members active on that date; guests and walk-ins never count in the rate."
            ).filter { it.isNotBlank() },
            glossary = listOf(
                GlossaryEntry("Gatherings recorded", "Gatherings in this month with at least one attendance row."),
                GlossaryEntry("Total present", "Members marked present at all listed gatherings combined."),
                GlossaryEntry("Average present", "Total present divided by the gatherings recorded."),
                GlossaryEntry("Best attended", "The gathering with the most members present."),
                GlossaryEntry("Guests and walk-ins", "Guests marked present plus anonymous visitors counted at the door."),
                GlossaryEntry("Present", "Members marked present at that gathering."),
                GlossaryEntry("Guests", "Guests marked present at that gathering."),
                GlossaryEntry("Walk-ins", "Anonymous visitors or children counted at the door, without a person record."),
                GlossaryEntry("First-timers", "People whose very first recorded attendance was this gathering."),
                GlossaryEntry("Rate", "Present members divided by the members active on that date.")
            ),
            includeGlossary = spec.includeGlossary,
            locationLabel = locationLabel(spec)
        )
    }

    // ---------- 7. Annual yearbook ----------

    private fun annualYearbook(
        spec: ReportSpec,
        inputs: InsightReportInputs,
        today: LocalDate,
        generatedAtMillis: Long
    ): ReportDocument {
        val year = spec.month.year
        val alive = alive(inputs)
        val memberScope = alive.filter { !it.isGuest }
        val byUuid = alive.associateBy { it.uuid }
        val firstDay = firstPresentDays(inputs.recorded)
        val yearStart = LocalDate.of(year, 1, 1)
        val yearEnd = LocalDate.of(year, 12, 31)
        val yearRecorded = inputs.recorded.filter { it.dateEpochDay in yearStart.toEpochDay()..yearEnd.toEpochDay() }

        data class MonthStat(
            val month: YearMonth,
            val services: Int,
            val attended: Int,
            val avg: Double?,
            val unique: Int,
            val rate: String
        )

        val monthStats = (1..12).map { m ->
            val month = YearMonth.of(year, m)
            val inMonth = yearRecorded.filter { YearMonth.from(LocalDate.ofEpochDay(it.dateEpochDay)) == month }
            var presentSum = 0
            var rateBaseSum = 0
            val uniquePeople = mutableSetOf<String>()
            for (g in inMonth) {
                val date = LocalDate.ofEpochDay(g.dateEpochDay)
                val presentIds = g.presentPersonUuids
                val presentMembers = memberScope.count { it.uuid in presentIds }
                val active = memberScope.count { it.uuid in presentIds || ReportBuilder.isActiveOn(it, date, firstDay) }
                presentSum += presentMembers
                rateBaseSum += active
                uniquePeople += presentIds.filter { byUuid[it]?.isGuest == false }
            }
            val services = inMonth.size
            MonthStat(
                month = month,
                services = services,
                attended = presentSum,
                avg = if (services == 0) null else presentSum.toDouble() / services,
                unique = uniquePeople.size,
                rate = pct(presentSum, rateBaseSum)
            )
        }

        val withData = monthStats.filter { it.services > 0 }
        val totalAttended = monthStats.sumOf { it.attended }
        val totalServices = monthStats.sumOf { it.services }
        val best = withData.maxByOrNull { it.avg ?: 0.0 }
        val lowest = withData.minByOrNull { it.avg ?: 0.0 }
        val everyoneInYear = yearRecorded.flatMap { it.presentPersonUuids }.distinct()
        val uniquePeople = everyoneInYear.count { byUuid[it]?.isGuest == false }

        // Newcomers: first ever recorded visit fell in this year.
        val firstVisitInYear = firstDay.filterValues { it in yearStart.toEpochDay()..yearEnd.toEpochDay() }
        val visitsByPerson = mutableMapOf<String, List<Long>>()
        for (g in inputs.recorded) {
            for (uuid in g.presentPersonUuids) visitsByPerson[uuid] = (visitsByPerson[uuid] ?: emptyList()) + g.dateEpochDay
        }
        data class CohortRow(val month: YearMonth, var first: Int = 0, var returned: Int = 0, var twoPlus: Int = 0, var members: Int = 0)
        val cohorts = (1..12).associate { m ->
            YearMonth.of(year, m) to CohortRow(YearMonth.of(year, m))
        }.toMutableMap()
        for ((uuid, firstDayOfPerson) in firstVisitInYear) {
            val row = cohorts[YearMonth.from(LocalDate.ofEpochDay(firstDayOfPerson))] ?: continue
            val days = visitsByPerson[uuid].orEmpty().sorted()
            row.first++
            if (days.size >= 2) row.twoPlus++
            if (days.any { it > firstDayOfPerson && it - firstDayOfPerson <= 30 }) row.returned++
            val person = byUuid[uuid]
            if (person != null && !person.isGuest) row.members++
        }
        val cohortRows = cohorts.values.toList()

        val profileMix = InsightsEngine.profileMix(memberScope.filter { !it.isArchived })

        val monthRows = monthStats.map { s ->
            listOf(
                s.month.format(DateTimeFormatter.ofPattern("MMMM", Locale.US)),
                s.services.toString(),
                s.attended.toString(),
                s.avg?.let { oneDecimal(it) } ?: "—",
                s.unique.toString(),
                s.rate
            )
        }
        val mixRows = profileMix.map { slice ->
            listOf(slice.code, slice.title, slice.count.toString(), pct(slice.count, profileMix.sumOf { it.count }))
        }
        val cohortTable = cohortRows.map { c ->
            listOf(
                c.month.format(DateTimeFormatter.ofPattern("MMMM", Locale.US)),
                c.first.toString(),
                c.returned.toString(),
                c.twoPlus.toString(),
                c.members.toString(),
                pct(c.returned, c.first)
            )
        }

        val headline = if (totalServices == 0) {
            "No services were recorded in $year."
        } else {
            buildString {
                append("In $year, $totalServices recorded service${if (totalServices == 1) "" else "s"} ")
                append("had $totalAttended attendance${if (totalAttended == 1) "" else "s"} — an average of ")
                append(oneDecimal(totalAttended.toDouble() / totalServices))
                append(" per service. ")
                if (best != null) {
                    append("The best month was ${best.month.format(DateTimeFormatter.ofPattern("MMMM", Locale.US))} ")
                    append("(average ${oneDecimal(best.avg ?: 0.0)}). ")
                }
                append("${firstVisitInYear.size} people came for the first time and $uniquePeople different members attended at least once.")
            }
        }

        return ReportDocument(
            kind = spec.kind,
            title = "Year in Review — $year",
            subtitle = "January – December $year · Monthly totals, growth and the newcomer story · Location: ${locationLabel(spec)}",
            generatedAtMillis = generatedAtMillis,
            sections = listOfNotNull(
                ParagraphSection(headline),
                KpiSection(
                    listOf(
                        Kpi("Recorded services", totalServices.toString()),
                        Kpi("Total attendance", totalAttended.toString()),
                        Kpi("Average per service", if (totalServices == 0) "—" else oneDecimal(totalAttended.toDouble() / totalServices)),
                        Kpi("Unique members", uniquePeople.toString()),
                        Kpi("First-time visitors", firstVisitInYear.size.toString()),
                        Kpi("Best month", best?.let { "${shortMonth(it.month)} · ${oneDecimal(it.avg ?: 0.0)}" } ?: "—")
                    )
                ),
                if (totalServices == 0) {
                    ParagraphSection("Nothing was recorded in $year yet.")
                } else {
                    ChartSection(
                        title = "Average attendance per service by month",
                        labels = monthStats.map { it.month.format(DateTimeFormatter.ofPattern("MMM yy", Locale.US)) },
                        values = monthStats.map { it.avg ?: Double.NaN }
                    )
                },
                TableSection(
                    title = "Month by month",
                    headers = listOf("Month", "Services", "Attendance", "Avg / service", "Unique people", "Rate"),
                    rows = monthRows,
                    columnWeights = listOf(1.1f, 0.8f, 1.0f, 1.0f, 1.05f, 0.8f),
                    aligns = listOf(CellAlign.LEFT) + List(5) { CellAlign.CENTER }
                ),
                TableSection(
                    title = "Newcomers by month of first visit",
                    headers = listOf("Month", "First visits", "Returned ≤30 days", "2+ visits", "Became members", "Returned %"),
                    rows = cohortTable,
                    columnWeights = listOf(1.1f, 0.85f, 1.15f, 0.85f, 1.15f, 0.9f),
                    aligns = listOf(CellAlign.LEFT) + List(5) { CellAlign.CENTER }
                ),
                if (mixRows.isNotEmpty()) {
                    TableSection(
                        title = "Profile mix (active members today)",
                        headers = listOf("Profile", "Description", "Active", "Share"),
                        rows = mixRows,
                        columnWeights = listOf(0.7f, 2.2f, 0.8f, 0.8f),
                        aligns = listOf(CellAlign.CENTER, CellAlign.LEFT, CellAlign.CENTER, CellAlign.CENTER)
                    )
                } else null
            ),
            footnotes = listOf(
                "Months with no recorded service show “—” and no bar. Lowest month: " +
                    (lowest?.let { "${shortMonth(it.month)} (avg ${oneDecimal(it.avg ?: 0.0)})" } ?: "—") + "."
            ),
            glossary = listOf(
                GlossaryEntry("Recorded services", "Gatherings in $year with at least one attendance row."),
                GlossaryEntry("Total attendance", "Every time a member was marked present in $year."),
                GlossaryEntry("Average per service", "Total attendance divided by recorded services."),
                GlossaryEntry("Unique members", "Different members marked present at least once in $year."),
                GlossaryEntry("First-time visitors", "People whose very first recorded attendance was in $year."),
                GlossaryEntry("Best month", "The month with the highest average attendance per service."),
                GlossaryEntry("Services", "Recorded services in that month."),
                GlossaryEntry("Attendance", "Member attendances in that month."),
                GlossaryEntry("Avg / service", "That month's attendance divided by its recorded services; “—” when none."),
                GlossaryEntry("Unique people", "Different members marked present that month."),
                GlossaryEntry("Rate", "Present divided by the members active on the same dates."),
                GlossaryEntry("First visits", "People whose first recorded attendance fell in that month."),
                GlossaryEntry("Returned ≤30 days", "Of those, how many came back within 30 days."),
                GlossaryEntry("2+ visits", "Of those, how many attended at least twice in total."),
                GlossaryEntry("Became members", "Of those, how many are members today."),
                GlossaryEntry("Returned %", "Returned within 30 days divided by first visits that month."),
                GlossaryEntry("Profile", "The main age-band profile of active members today."),
                GlossaryEntry("Share", "That profile's part of all active members.")
            ),
            includeGlossary = spec.includeGlossary,
            locationLabel = locationLabel(spec)
        )
    }
}
