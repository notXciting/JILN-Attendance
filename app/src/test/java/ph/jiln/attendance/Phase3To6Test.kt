package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.AttendanceRole
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.GatheringType
import ph.jiln.attendance.data.LegacyAttendance
import ph.jiln.attendance.data.Location
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonQrToken
import ph.jiln.attendance.data.PersonStatus
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.QrTokens
import ph.jiln.attendance.data.ReportPresetCodec
import ph.jiln.attendance.data.DuplicateDetection
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.data.VersionVector
import ph.jiln.attendance.export.AttendanceSheetBuilder
import ph.jiln.attendance.export.ExportPeriod
import ph.jiln.attendance.report.KpiSection
import ph.jiln.attendance.report.OverallPeriod
import ph.jiln.attendance.report.OverallReportBuilder
import ph.jiln.attendance.report.ReportBuilder
import ph.jiln.attendance.report.ReportFormat
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportSetupState
import ph.jiln.attendance.report.ReportSpec
import ph.jiln.attendance.report.TableSection
import java.time.LocalDate
import java.time.YearMonth

class Phase3To6Test {

    private val today = LocalDate.of(2026, 12, 20)
    private val mainLoc = Location(uuid = SyncIds.mainChurchUuid, name = "Main Church", isMainChurch = true, sortOrder = 0)
    private val extLoc = Location(uuid = SyncIds.topasSogodUuid, name = "Topas Sogod", sortOrder = 1)
    private val sundayType = GatheringType(uuid = SyncIds.sundayServiceTypeUuid, name = "Sunday Service", isSundayService = true, sortOrder = 0)
    private val prayerType = GatheringType(uuid = SyncIds.prayerMeetingTypeUuid, name = "Prayer Meeting", sortOrder = 1)

    private fun member(uuid: String, name: String, guest: Boolean = false, profile: Profile = Profile.YA, home: String = SyncIds.mainChurchUuid) = Person(
        uuid = uuid, name = name, phone = "", profile = profile.code,
        status = if (guest) PersonStatus.GUEST.name else PersonStatus.MEMBER.name,
        homeLocationUuid = home, createdAt = 0L, updatedAt = 0L
    )

    private fun gathering(uuid: String, location: String, date: LocalDate, type: String = SyncIds.sundayServiceTypeUuid) = Gathering(
        uuid = uuid, typeUuid = type, locationUuid = location, dateEpochDay = date.toEpochDay(),
        title = if (type == SyncIds.sundayServiceTypeUuid) "Sunday Service" else "Prayer Meeting",
        createdAt = 0L, updatedAt = 0L
    )

    private fun att(uuid: String, person: String, gathering: String, role: AttendanceRole = AttendanceRole.ATTENDEE, deleted: Long? = null) =
        AttendanceRecord(
            uuid = SyncIds.attendanceUuid(person, gathering), personUuid = person, gatheringUuid = gathering, role = role.name,
            createdAt = 0L, updatedAt = 100L, updatedByDevice = "dev-a",
            versionVector = VersionVector.encode(mapOf("dev-a" to 1L)), deletedAt = deleted
        )

    private fun meta(p: Person, vv: Map<String, Long> = mapOf("dev-a" to 1L), updated: Long = 100L) = p.copy(
        updatedAt = updated, updatedByDevice = "dev-a", versionVector = VersionVector.encode(vv)
    )

    // --------------------------------------------------------- Phase 3 guests

    @Test
    fun guestPresentAtSundayStillAppearsOnSheetUnderGuestProfile() {
        val memberP = member("m1", "Member One", profile = Profile.YA)
        val guestP = member("g1", "Guest One", guest = true, profile = Profile.FT)
        val sunday = LocalDate.of(2026, 12, 6)
        val rows = AttendanceSheetBuilder.buildRows(
            listOf(memberP, guestP),
            listOf(LegacyAttendance("m1", sunday.toEpochDay()), LegacyAttendance("g1", sunday.toEpochDay())),
            ExportPeriod.Monthly(YearMonth.of(2026, 12), locationName = "Topas Sogod")
        )
        assertEquals(listOf("Member One", "Guest One"), rows.map { it.name })
        assertEquals(Profile.YA, rows[0].profile)
        assertEquals(Profile.FT, rows[1].profile)
        assertTrue(ExportPeriod.Monthly(YearMonth.of(2026, 12), locationName = "Topas Sogod").heading.contains("Topas Sogod"))
    }

    @Test
    fun rosterAndAbsenteeExcludeGuestsButSundayGuestTablesIncludeThem() {
        val memberP = member("m1", "Member One", profile = Profile.W, home = SyncIds.mainChurchUuid)
        val guestP = member("g1", "Guest One", guest = true, profile = Profile.FT)
        val sunday = LocalDate.of(2026, 12, 6)
        val att = listOf(
            LegacyAttendance("m1", sunday.toEpochDay()),
            LegacyAttendance("g1", sunday.toEpochDay())
        )
        val roster = ReportBuilder.build(
            ReportSpec(ReportKind.ROSTER), listOf(memberP, guestP), att, today = today
        )
        val rosterRows = roster.sections.filterIsInstance<TableSection>().single().rows
        assertEquals(1, rosterRows.size)
        assertEquals("Member One", rosterRows[0][1])

        val followUp = ReportBuilder.build(
            ReportSpec(ReportKind.FOLLOW_UP, absentThreshold = 1, sunday = sunday, asOf = today),
            listOf(memberP, guestP), att, today = today
        )
        val followRows = followUp.sections.filterIsInstance<TableSection>().firstOrNull()?.rows.orEmpty()
        assertTrue(followRows.none { it[1] == "Guest One" })

        val sundayDoc = ReportBuilder.build(
            ReportSpec(ReportKind.SUNDAY_SERVICE, month = YearMonth.of(2026, 12), sunday = sunday),
            listOf(memberP, guestP), att, today = today
        )
        val guestTable = sundayDoc.sections.filterIsInstance<TableSection>()
            .firstOrNull { it.title == "First-timers present" }
        assertNotNull(guestTable)
        assertTrue(guestTable!!.rows.any { it[0] == "Guest One" })
    }

    // ------------------------------------------------------- Duplicate review

    @Test
    fun duplicateCandidatesFlagLikelyDuplicates() {
        val people = listOf(
            meta(member("p1", "Maria  Santos")),
            meta(member("p2", "maria santos")),
            meta(member("p3", "Unique Person"))
        )
        val pairs = DuplicateDetection.candidates(people)
        assertEquals(1, pairs.size)
        assertEquals(setOf("p1", "p2"), setOf(pairs[0].first.uuid, pairs[0].second.uuid))
    }

    // ------------------------------------------------- Phase 5/6 reports

    @Test
    fun overallReportFiltersGuestsAndTypesAndShowsTotals() {
        val day = LocalDate.of(2026, 12, 6)
        val morning = gathering("g-main", SyncIds.mainChurchUuid, day)
        val afternoon = gathering("g-ext", SyncIds.topasSogodUuid, day)
        val prayer = gathering("g-prayer", SyncIds.mainChurchUuid, day, SyncIds.prayerMeetingTypeUuid)
        val people = listOf(
            meta(member("m1", "Member One")),
            meta(member("m2", "Member Two")),
            meta(member("g1", "Guest One", guest = true, profile = Profile.FT))
        )
        val attendance = listOf(
            att("a1", "m1", "g-main"),
            att("a2", "m2", "g-main"),
            att("a3", "m1", "g-ext"),
            att("a4", "g1", "g-main"),
            att("a5", "m2", "g-prayer")
        )
        val spec = ReportSpec(
            kind = ReportKind.OVERALL, overallPeriod = OverallPeriod.MONTHLY,
            month = YearMonth.of(2026, 12),
            gatheringTypeUuids = setOf(SyncIds.sundayServiceTypeUuid),
            includeGuests = false
        )
        val doc = OverallReportBuilder.build(
            spec, people, listOf(morning, afternoon, prayer), listOf(mainLoc, extLoc),
            listOf(sundayType, prayerType), attendance, 0L
        )
        val kpis = doc.sections.filterIsInstance<KpiSection>().first().items.associate { it.label to it.value }
        assertEquals("3", kpis["Total attendance"])
        assertEquals("2", kpis["Unique people"])
        assertEquals("2", kpis["Gatherings"])

        val withGuests = OverallReportBuilder.build(
            spec.copy(includeGuests = true), people,
            listOf(morning, afternoon, prayer), listOf(mainLoc, extLoc),
            listOf(sundayType, prayerType), attendance, 0L
        )
        val k2 = withGuests.sections.filterIsInstance<KpiSection>().first().items.associate { it.label to it.value }
        assertEquals("4", k2["Total attendance"])
        assertEquals("3", k2["Unique people"])
    }

    @Test
    fun overallCountsAndAveragesOnlyGatheringsWithAttendanceRecorded() {
        val day = LocalDate.of(2026, 12, 6)
        val recorded = gathering("g-main", SyncIds.mainChurchUuid, day)
        val empty = gathering("g-ext", SyncIds.topasSogodUuid, day.plusDays(7))
        val people = listOf(meta(member("m1", "Member One")), meta(member("m2", "Member Two")))
        val attendance = listOf(att("a1", "m1", "g-main"), att("a2", "m2", "g-main"))
        val spec = ReportSpec(
            kind = ReportKind.OVERALL, overallPeriod = OverallPeriod.MONTHLY,
            month = YearMonth.of(2026, 12),
            gatheringTypeUuids = setOf(SyncIds.sundayServiceTypeUuid),
            includeGuests = false
        )
        val doc = OverallReportBuilder.build(
            spec, people, listOf(recorded, empty), listOf(mainLoc, extLoc),
            listOf(sundayType, prayerType), attendance, 0L
        )
        val kpis = doc.sections.filterIsInstance<KpiSection>().first().items.associate { it.label to it.value }
        // Seven days later is still December: both Sunday gatherings are in range,
        // but only the one with attendance recorded is counted.
        assertEquals("1", kpis["Gatherings"])
        assertEquals("2.0", kpis["Average per gathering"])
        assertEquals("2", kpis["Total attendance"])
        assertTrue(doc.glossary.any { it.term == "Gatherings" && it.meaning.contains("have attendance recorded") })
    }
    @Test
    fun overallWeeklyYearlyCustomRangesResolve() {
        val weekly = ReportSpec(kind = ReportKind.OVERALL, overallPeriod = OverallPeriod.WEEKLY, sunday = LocalDate.of(2026, 12, 9))
        val (ws, we) = OverallReportBuilder.effectiveRange(weekly)
        assertEquals(LocalDate.of(2026, 12, 6), ws)
        assertEquals(LocalDate.of(2026, 12, 12), we)

        val yearly = ReportSpec(kind = ReportKind.OVERALL, overallPeriod = OverallPeriod.YEARLY, month = YearMonth.of(2026, 5))
        val (ys, ye) = OverallReportBuilder.effectiveRange(yearly)
        assertEquals(LocalDate.of(2026, 1, 1), ys)
        assertEquals(LocalDate.of(2026, 12, 31), ye)

        val custom = ReportSpec(
            kind = ReportKind.OVERALL, overallPeriod = OverallPeriod.CUSTOM,
            startDate = LocalDate.of(2026, 11, 15), endDate = LocalDate.of(2026, 12, 15)
        )
        val (cs, ce) = OverallReportBuilder.effectiveRange(custom)
        assertEquals(LocalDate.of(2026, 11, 15), cs)
        assertEquals(LocalDate.of(2026, 12, 15), ce)
    }

    @Test
    fun reportPresetCodecRoundTripsSetupState() {
        val state = ReportSetupState(
            format = ReportFormat.CSV,
            includeGuests = true,
            overallPeriod = OverallPeriod.CUSTOM,
            startDate = LocalDate.of(2026, 11, 1),
            endDate = LocalDate.of(2026, 11, 30),
            gatheringTypeUuids = setOf(SyncIds.sundayServiceTypeUuid)
        )
        val decoded = ReportPresetCodec.decode(ReportPresetCodec.encode(state))
        assertEquals(ReportFormat.CSV, decoded.format)
        assertTrue(decoded.includeGuests)
        assertEquals(OverallPeriod.CUSTOM, decoded.overallPeriod)
        assertEquals(LocalDate.of(2026, 11, 1), decoded.startDate)
        assertEquals(setOf(SyncIds.sundayServiceTypeUuid), decoded.gatheringTypeUuids)
    }
}
