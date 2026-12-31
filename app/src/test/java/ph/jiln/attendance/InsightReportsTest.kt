package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.AttendanceStatus
import ph.jiln.attendance.data.ContactLog
import ph.jiln.attendance.data.ContactMethod
import ph.jiln.attendance.data.FollowUpKind
import ph.jiln.attendance.data.FollowUpStatus
import ph.jiln.attendance.data.FollowUpTask
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.GatheringType
import ph.jiln.attendance.data.LegacyAttendance
import ph.jiln.attendance.data.MemberMetrics
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonQrToken
import ph.jiln.attendance.data.PersonStatus
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.report.InsightReportInputs
import ph.jiln.attendance.report.InsightReports
import ph.jiln.attendance.report.Kpi
import ph.jiln.attendance.report.KpiSection
import ph.jiln.attendance.report.ParagraphSection
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportSpec
import ph.jiln.attendance.report.TableSection
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/**
 * Insight-family report builders (first-timer retention, member summary, care
 * status, birthdays, data quality, gathering summary, annual yearbook).
 * Fixture (same as InsightsEngineTest): four recorded services in March 2026:
 *   Mar 1:  Ana, Bob, Cara     Mar 8:  Ana, Bob
 *   Mar 15: Ana                Mar 22: Ana, Cara, Grace (guest)
 */
class InsightReportsTest {

    private val today = LocalDate.of(2026, 3, 25)
    private val march = YearMonth.of(2026, 3)

    private val ana = member("ana", "Ana Reyes", Profile.YA)
    private val bob = member("bob", "Bob Tan", Profile.KKB)
    private val cara = member("cara", "Cara Lim", Profile.W)
    private val dan = member("dan", "Dan Cruz", Profile.M)
    private val guest = guest("guest1", "Grace Guest")
    private val people = listOf(ana, bob, cara, dan, guest)

    private val dates = listOf(1, 8, 15, 22).map { LocalDate.of(2026, 3, it) }
    private val gatherings = dates.mapIndexed { i, d ->
        Gathering(
            uuid = "g$i", typeUuid = SyncIds.sundayServiceTypeUuid,
            locationUuid = SyncIds.mainChurchUuid, dateEpochDay = d.toEpochDay(),
            title = "Sunday Service", createdAt = 0L, updatedAt = 0L
        )
    }
    private val attendance = listOf(
        mark("ana", "g0"), mark("bob", "g0"), mark("cara", "g0"),
        mark("ana", "g1"), mark("bob", "g1"),
        mark("ana", "g2"),
        mark("ana", "g3"), mark("cara", "g3"), mark("guest1", "g3")
    )
    private val types = listOf(
        GatheringType(
            uuid = SyncIds.sundayServiceTypeUuid, name = "Sunday Service",
            isSundayService = true, createdAt = 0L, updatedAt = 0L
        )
    )

    private fun member(uuid: String, name: String, profile: Profile) = Person(
        uuid = uuid, name = name, phone = "", profile = profile.code,
        createdAt = 0L, updatedAt = 0L
    )

    private fun guest(uuid: String, name: String) = Person(
        uuid = uuid, name = name, phone = "", profile = Profile.VISIT.code,
        status = PersonStatus.GUEST.name, createdAt = 0L, updatedAt = 0L
    )

    private fun mark(personUuid: String, gatheringUuid: String, status: AttendanceStatus = AttendanceStatus.PRESENT) =
        AttendanceRecord(
            uuid = SyncIds.attendanceUuid(personUuid, gatheringUuid),
            personUuid = personUuid, gatheringUuid = gatheringUuid,
            status = status.name, createdAt = 0L, updatedAt = 0L
        )

    private fun millisOf(date: LocalDate): Long =
        date.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun inputs(
        people: List<Person> = this.people,
        gatherings: List<Gathering> = this.gatherings,
        tasks: List<FollowUpTask> = emptyList(),
        contacts: List<ContactLog> = emptyList(),
        qrTokens: List<PersonQrToken> = emptyList()
    ) = InsightReportInputs(
        people = people,
        recorded = MemberMetrics.recordedGatherings(gatherings, attendance),
        gatherings = gatherings,
        types = types,
        tasks = tasks,
        contacts = contacts,
        qrTokens = qrTokens
    )

    private fun build(
        kind: ReportKind,
        month: YearMonth = march,
        monthsBack: Int = 6,
        includeGuests: Boolean = false,
        includeGlossary: Boolean = false,
        gatheringTypeUuids: Set<String>? = null,
        source: InsightReportInputs = inputs()
    ) = InsightReports.build(
        ReportSpec(
            kind = kind, month = month, asOf = today, monthsBack = monthsBack,
            includeGuests = includeGuests, includeGlossary = includeGlossary,
            gatheringTypeUuids = gatheringTypeUuids
        ),
        source, today = today, generatedAtMillis = 0L
    )

    private fun kpi(doc: ph.jiln.attendance.report.ReportDocument): Map<String, String> =
        doc.sections.filterIsInstance<KpiSection>().flatMap { it.items }.associate { it.label to it.value }

    private fun tables(doc: ph.jiln.attendance.report.ReportDocument): List<TableSection> =
        doc.sections.filterIsInstance<TableSection>()

    @Test
    fun `first-timer retention counts cohorts and pending welcome visits`() {
        val tasks = listOf(
            FollowUpTask(
                uuid = "t1", personUuid = "guest1", kind = FollowUpKind.FIRST_TIMER.name,
                status = FollowUpStatus.OPEN.name, createdAt = millisOf(LocalDate.of(2026, 3, 23)),
                updatedAt = 0L
            ),
            FollowUpTask(
                uuid = "t2", personUuid = "dan", kind = FollowUpKind.WELCOME.name,
                status = FollowUpStatus.DONE.name, createdAt = millisOf(LocalDate.of(2026, 3, 23)),
                updatedAt = 0L
            )
        )
        val doc = build(ReportKind.FIRST_TIMER_RETENTION, source = inputs(tasks = tasks))
        val kpi = kpi(doc)
        // First visits: Ana, Bob, Cara (Mar 1) and Grace (Mar 22) = 4.
        assertEquals("4", kpi["First visits"])
        // Ana, Bob and Cara all returned within 30 days; Grace has not (yet).
        assertEquals("3 · 75%", kpi["Returned within 30 days"])
        assertEquals("3 · 75%", kpi["2+ visits"])
        assertEquals("3 · 75%", kpi["Became members"])

        val cohort = tables(doc).first { it.title == "Cohort by first-visit month" }
        val mar = cohort.rows.first { it[0] == "March 2026" }
        assertEquals(listOf("March 2026", "4", "3", "3", "3", "75%"), mar)

        // Only the open first-timer task is listed, with days waiting since 23 Mar.
        val welcome = tables(doc).first { it.title == "Awaiting a welcome visit" }
        assertEquals(1, welcome.rows.size)
        assertEquals("Grace Guest", welcome.rows[0][1])
        assertEquals("2", welcome.rows[0][4])
    }

    @Test
    fun `member attendance summary lists rates and streaks`() {
        val doc = build(ReportKind.MEMBER_ATTENDANCE_SUMMARY)
        val kpi = kpi(doc)
        assertEquals("4", kpi["People listed"])
        assertEquals("4", kpi["Services in range"])
        // Attended / possible: Ana 4/4, Bob 2/4, Cara 2/4, Dan 0/4 = 8/16.
        assertEquals("50%", kpi["Average attendance rate"])
        assertEquals("1", kpi["Perfect attendance"])

        val table = tables(doc).single()
        val byName = table.rows.associateBy { it[0] }
        assertEquals("100%", byName.getValue("Ana Reyes")[4])
        assertEquals("4", byName.getValue("Ana Reyes")[5]) // attended all four, ended on the latest
        assertEquals("50%", byName.getValue("Bob Tan")[4])
        assertEquals("0%", byName.getValue("Dan Cruz")[4])
        assertEquals("Never", byName.getValue("Dan Cruz")[7])
        // Guest is hidden unless asked for; Dan is not a guest so he stays.
        assertFalse(byName.containsKey("Grace Guest"))

        val withGuests = build(ReportKind.MEMBER_ATTENDANCE_SUMMARY, includeGuests = true)
        assertEquals("5", kpi(withGuests)["People listed"])
    }

    @Test
    fun `care status reports tasks and contacts`() {
        val tasks = listOf(
            FollowUpTask(
                uuid = "t1", personUuid = "ana", kind = FollowUpKind.ABSENT.name,
                status = FollowUpStatus.OPEN.name, dueEpochDay = today.minusDays(2).toEpochDay(),
                assignedTo = "Elder Joy", createdAt = millisOf(LocalDate.of(2026, 3, 20)), updatedAt = 0L
            ),
            FollowUpTask(
                uuid = "t2", personUuid = "bob", kind = FollowUpKind.WELCOME.name,
                status = FollowUpStatus.SNOOZED.name, createdAt = millisOf(LocalDate.of(2026, 3, 18)), updatedAt = 0L
            ),
            FollowUpTask(
                uuid = "t3", personUuid = "cara", kind = FollowUpKind.BIRTHDAY.name,
                status = FollowUpStatus.DONE.name, createdAt = millisOf(LocalDate.of(2026, 3, 10)), updatedAt = 0L
            )
        )
        val contacts = listOf(
            ContactLog(
                uuid = "c1", personUuid = "ana", at = millisOf(today),
                method = ContactMethod.CALL.name, summary = "Prayed together",
                nextStep = "Visit next week", createdAt = 0L, updatedAt = 0L
            ),
            ContactLog(
                uuid = "c2", personUuid = "bob", at = millisOf(today.minusDays(10)),
                method = ContactMethod.TEXT.name, summary = "Checked in",
                createdAt = 0L, updatedAt = 0L
            )
        )
        val doc = build(ReportKind.CARE_STATUS, source = inputs(tasks = tasks, contacts = contacts))
        val kpi = kpi(doc)
        assertEquals("1 · 1 overdue", kpi["Open tasks"])
        assertEquals("1", kpi["Snoozed"])
        assertEquals("1", kpi["Done"])
        assertEquals("1", kpi["Contacts this week"])
        assertEquals("2", kpi["Total contacts"])

        val pending = tables(doc).first { it.title == "Open and snoozed tasks, oldest first" }
        assertEquals(2, pending.rows.size)
        // Oldest first: Bob (18 Mar) before Ana (20 Mar).
        assertEquals("Bob Tan", pending.rows[0][1])
        assertEquals("Snoozed", pending.rows[0][3])
        assertEquals("Ana Reyes", pending.rows[1][1])
        assertEquals("Elder Joy", pending.rows[1][6])

        val methods = tables(doc).first { it.title == "Contact log by method" }
        assertEquals(2, methods.rows.size)
        assertTrue(methods.rows.any { it[0] == "Call" && it[1] == "1" && it[2] == "1" && it[3] == "50%" })

        val recent = tables(doc).first { it.title == "Recent contact attempts" }
        assertEquals(2, recent.rows.size)
        assertEquals("Ana Reyes", recent.rows[0][1]) // newest first
        assertEquals("Prayed together", recent.rows[0][3])
    }

    @Test
    fun `birthday calendar lists birthdays and joining anniversaries for the month`() {
        val withDates = listOf(
            ana.copy(birthdateEpochDay = LocalDate.of(1990, 3, 10).toEpochDay()),
            bob.copy(createdAt = millisOf(LocalDate.of(2024, 3, 15))),
            cara.copy(birthdateEpochDay = LocalDate.of(1985, 7, 4).toEpochDay()),
            dan
        ) + guest
        val doc = build(ReportKind.BIRTHDAY_CALENDAR, source = inputs(people = withDates))
        val kpi = kpi(doc)
        assertEquals("1", kpi["Birthdays this month"])
        assertEquals("0", kpi["In the next 7 days"]) // 10 March already passed
        assertEquals("1", kpi["Joining anniversaries"])

        val birthdays = tables(doc).first { it.title == "Birthdays in March 2026" }
        assertEquals(1, birthdays.rows.size)
        assertEquals("Ana Reyes", birthdays.rows[0][3])
        assertEquals("36", birthdays.rows[0][4])

        val anniversaries = tables(doc).first { it.title == "Joined in March 2026" }
        assertEquals(1, anniversaries.rows.size)
        assertEquals("Bob Tan", anniversaries.rows[0][2])
        assertEquals("2", anniversaries.rows[0][4])
    }

    @Test
    fun `data quality flags gaps and clears when records are complete`() {
        val doc = build(ReportKind.DATA_QUALITY)
        val kpi = kpi(doc)
        assertEquals("6", kpi["Checks run"])
        // Four active members with no phone, no birthdate and no QR token.
        assertEquals("12", kpi["Findings"])
        assertEquals("4", kpi["Entries needing review"])
        val checks = tables(doc).first { it.title == "Checks" }.rows.associateBy { it[0] }
        assertEquals("4", checks.getValue("Missing phone")[1])
        assertEquals("4", checks.getValue("Missing birthdate")[1])
        assertEquals("4", checks.getValue("Active member without QR")[1])
        assertEquals("0", checks.getValue("Guest with 3+ visits")[1])

        val complete = listOf(ana, bob, cara, dan).mapIndexed { i, p ->
            p.copy(
                phone = "0917000000$i",
                birthdateEpochDay = LocalDate.of(1990, 1, 1).plusDays(i.toLong()).toEpochDay()
            )
        } + guest
        val tokens = complete.filter { !it.isGuest }.map { p ->
            PersonQrToken(token = "tok-${p.uuid}", personUuid = p.uuid, isPrimary = true, createdAt = 0L)
        }
        val clean = build(ReportKind.DATA_QUALITY, source = inputs(people = complete, qrTokens = tokens))
        assertEquals("0", kpi(clean)["Findings"])
        assertTrue(clean.sections.any {
            it is ParagraphSection && it.text.startsWith("Everything checked looks complete")
        })

        // Same phone on two people is a likely duplicate.
        val dupPhone = complete.map { p ->
            if (p.uuid == "bob") p.copy(phone = "09170000000") else p
        }
        val flagged = build(ReportKind.DATA_QUALITY, source = inputs(people = dupPhone, qrTokens = tokens))
        val dupChecks = tables(flagged).first { it.title == "Checks" }.rows.associateBy { it[0] }
        assertEquals("1", dupChecks.getValue("Same phone on several people")[1])
    }

    @Test
    fun `gathering summary lists each recorded gathering`() {
        val withWalkIns = gatherings.map { if (it.uuid == "g3") it.copy(walkInCount = 2, timeMinutes = 9 * 60) else it }
        val doc = build(ReportKind.GATHERING_SUMMARY, source = inputs(gatherings = withWalkIns))
        val kpi = kpi(doc)
        assertEquals("4", kpi["Gatherings recorded"])
        assertEquals("8", kpi["Total present"])
        assertEquals("2.0", kpi["Average present"])
        assertEquals("3", kpi["Guests and walk-ins"])
        assertEquals("Mar 1, 2026 · 3", kpi["Best attended"])

        val table = tables(doc).single()
        assertEquals(4, table.rows.size)
        val first = table.rows[0]
        assertEquals("Sunday Service", first[1])
        assertEquals("3", first[4]) // present members
        assertEquals("0", first[5]) // guests
        assertEquals("3", first[7]) // first-timers on the opening service
        assertEquals("75%", first[8])
        val last = table.rows[3]
        assertEquals("9:00 AM", last[3])
        assertEquals("2", last[4]) // Ana and Cara; Grace is a guest
        assertEquals("1", last[5])
        assertEquals("2", last[6])
        assertEquals("1", last[7]) // Grace's first visit was this service
        assertEquals("50%", last[8])

        // A type filter that matches nothing: no table, clear paragraph.
        val empty = build(
            ReportKind.GATHERING_SUMMARY,
            gatheringTypeUuids = setOf("other-type"),
            source = inputs(gatherings = withWalkIns)
        )
        assertEquals("0", kpi(empty)["Gatherings recorded"])
        assertTrue(empty.sections.any { it is ParagraphSection })
    }

    @Test
    fun `annual yearbook summarises the year`() {
        val doc = build(ReportKind.ANNUAL_YEARBOOK, month = YearMonth.of(2026, 3))
        assertEquals("Year in Review — 2026", doc.title)
        val kpi = kpi(doc)
        assertEquals("4", kpi["Recorded services"])
        assertEquals("8", kpi["Total attendance"])
        assertEquals("2.0", kpi["Average per service"])
        assertEquals("3", kpi["Unique members"])
        assertEquals("4", kpi["First-time visitors"])
        assertEquals("Mar 2026 · 2.0", kpi["Best month"])
        val mar = tables(doc).first { it.title == "Month by month" }.rows.first { it[0] == "March" }
        assertEquals(listOf("March", "4", "8", "2.0", "3", "50%"), mar)
        val cohort = tables(doc).first { it.title == "Newcomers by month of first visit" }
            .rows.first { it[0] == "March" }
        assertEquals(listOf("March", "4", "3", "3", "3", "75%"), cohort)

        val empty = build(ReportKind.ANNUAL_YEARBOOK, month = YearMonth.of(2020, 1))
        assertEquals("0", kpi(empty)["Recorded services"])
    }

    @Test
    fun `legacy date-only inputs build every new kind`() {
        val members = listOf(
            Person(uuid = "p1", name = "Ana Reyes", profile = Profile.W.code, createdAt = 0L),
            Person(uuid = "p2", name = "Juan Cruz", profile = Profile.M.code, createdAt = 0L)
        )
        val legacy = listOf(
            LegacyAttendance(personUuid = "p1", dateEpochDay = LocalDate.of(2026, 12, 6).toEpochDay()),
            LegacyAttendance(personUuid = "p2", dateEpochDay = LocalDate.of(2026, 12, 6).toEpochDay()),
            LegacyAttendance(personUuid = "p1", dateEpochDay = LocalDate.of(2026, 12, 13).toEpochDay())
        )
        val dec = YearMonth.of(2026, 12)
        for (kind in InsightReports.KINDS) {
            val doc = InsightReports.build(
                ReportSpec(kind = kind, month = dec, asOf = LocalDate.of(2026, 12, 16)),
                InsightReports.legacyInputs(members, legacy),
                today = LocalDate.of(2026, 12, 16), generatedAtMillis = 0L
            )
            assertEquals(kind, doc.kind)
            assertTrue("$kind title blank", doc.title.isNotBlank())
            assertTrue("$kind has no sections", doc.sections.isNotEmpty())
            assertTrue("$kind glossary blank", doc.glossary.all { it.term.isNotBlank() && it.meaning.isNotBlank() })
            assertTrue("$kind missing KPI glossary", run {
                val terms = doc.glossary.map { it.term }.toSet()
                doc.sections.filterIsInstance<KpiSection>().flatMap { it.items }.all { it.label in terms }
            })
            val csv = ph.jiln.attendance.report.ReportCsv.write(doc)
            assertTrue("$kind CSV blank", csv.isNotEmpty())
            val xlsx = ph.jiln.attendance.report.ReportXlsx.write(doc)
            assertTrue("$kind XLSX blank", xlsx.isNotEmpty())
            assertEquals("PK", String(xlsx, 0, 2))
        }
    }

    @Test
    fun `include glossary flag flows through the insight reports`() {
        val doc = build(ReportKind.MEMBER_ATTENDANCE_SUMMARY, includeGlossary = true)
        assertTrue(doc.includeGlossary)
        assertFalse(build(ReportKind.MEMBER_ATTENDANCE_SUMMARY).includeGlossary)
    }

    @Test
    fun `kpi helper types stay stable`() {
        // Guards the KPI shape used above: labels are non-blank and values are strings.
        val kpi = Kpi("Label", "Value")
        assertEquals("Label", kpi.label)
        assertEquals("Value", kpi.value)
    }
}
