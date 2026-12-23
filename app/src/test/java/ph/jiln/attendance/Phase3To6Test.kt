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
import ph.jiln.attendance.data.SyncCodec
import ph.jiln.attendance.data.SyncMerger
import ph.jiln.attendance.data.SyncPayload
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

    private fun syncPayload(
        people: List<Person> = emptyList(),
        attendance: List<AttendanceRecord> = emptyList(),
        gatherings: List<Gathering> = emptyList(),
        tokens: List<PersonQrToken> = emptyList(),
        sourceRole: String = "MAIN",
        assigned: String? = null,
        epoch: String = "epoch-1"
    ) = SyncPayload(
        sourceDeviceId = "source-dev", sourceDeviceName = "Phone",
        sourceRole = sourceRole, sourceAssignedLocationUuid = assigned, syncEpoch = epoch,
        locations = listOf(mainLoc, extLoc), gatheringTypes = listOf(sundayType, prayerType),
        people = people, qrTokens = tokens, gatherings = gatherings, attendance = attendance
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

    // --------------------------------------------------------- Phase 4 sync

    @Test
    fun syncCodecRoundTripsAndIsIdempotentOnReimport() {
        val p = meta(member("p1", "Maria Santon"))
        val g = gathering(SyncIds.sundayGatheringUuid(SyncIds.mainChurchUuid, LocalDate.of(2026, 12, 6).toEpochDay()), SyncIds.mainChurchUuid, LocalDate.of(2026, 12, 6))
        val a = att(SyncIds.attendanceUuid("p1", g.uuid), "p1", g.uuid)
        val payload = syncPayload(people = listOf(p), gatherings = listOf(g), attendance = listOf(a))
        val decoded = SyncCodec.parse(SyncCodec.build(payload))
        assertEquals("Maria Santon", decoded.people.single().name)
        assertEquals(a.uuid, decoded.attendance.single().uuid)
        // Importing into an empty DB then again: second import is a no-op.
        val first = SyncMerger.merge(
            syncPayload(), decoded, 10_000L, "MAIN", null, "epoch-1", true
        )
        assertEquals(1, first.summary.addedPeople)
        assertEquals(1, first.summary.addedAttendance)
        val second = SyncMerger.merge(
            first.merged.copy(sourceDeviceId = "local"), decoded, 20_000L, "MAIN", null, "epoch-1", true
        )
        assertEquals(0, second.summary.addedPeople)
        assertEquals(0, second.summary.updatedPeople)
        assertEquals(0, second.summary.addedAttendance)
        assertTrue(second.summary.conflicts.isEmpty())
    }

    @Test
    fun identicalConcurrentRecordsJoinSilently() {
        val pA = meta(member("p1", "Same Person"), mapOf("dev-a" to 1L), 100L)
        val pB = meta(member("p1", "Same Person"), mapOf("dev-b" to 2L), 200L)
        val incoming = syncPayload(people = listOf(pB))
        val outcome = SyncMerger.merge(
            syncPayload(people = listOf(pA)), incoming, 1_000L, "MAIN", null, "epoch-1", true
        )
        assertTrue(outcome.summary.conflicts.isEmpty())
        assertEquals(mapOf("dev-a" to 1L, "dev-b" to 2L), outcome.merged.people.single().versionMap)
    }

    @Test
    fun concurrentPersonConflictResolvesNewestAndListsConflict() {
        val local = meta(member("p1", "Old Name"), mapOf("dev-a" to 1L), 100L)
        val incoming = meta(member("p1", "New Name"), mapOf("dev-b" to 1L), 200L)
        val outcome = SyncMerger.merge(
            syncPayload(people = listOf(local)), syncPayload(people = listOf(incoming)),
            1_000L, "MAIN", null, "epoch-1", true
        )
        assertEquals("New Name", outcome.merged.people.single().name)
        assertEquals(1, outcome.summary.updatedPeople)
        assertTrue(outcome.summary.conflicts.isEmpty())
        val conflict = outcome.summary.personConflicts.single()
        assertEquals("New Name", conflict.personName)
        assertTrue(conflict.keptIncoming)
        val nameField = conflict.fields.first { it.field == "Name" }
        assertEquals("New Name", nameField.kept)
        assertEquals("Old Name", nameField.lost)
    }

    @Test
    fun tombstonedAttendanceIsNotRevivedByStaleFile() {
        val g = gathering("g1", SyncIds.mainChurchUuid, LocalDate.of(2026, 12, 6))
        val activeOld = att("a1", "p1", "g1", deleted = null)
        val deletedNew = activeOld.copy(
            deletedAt = 500L, updatedAt = 500L,
            versionVector = VersionVector.encode(mapOf("dev-a" to 2L))
        )
        val outcome = SyncMerger.merge(
            syncPayload(gatherings = listOf(g), attendance = listOf(deletedNew)),
            syncPayload(gatherings = listOf(g), attendance = listOf(activeOld)),
            1_000L, "MAIN", null, "epoch-1", true
        )
        assertEquals(true, outcome.merged.attendance.single().deletedAt != null)
    }

    @Test
    fun teamImportDoesNotAcceptOtherLocationsAttendance() {
        val locG = gathering("g-ext", SyncIds.topasSogodUuid, LocalDate.of(2026, 12, 6))
        val locMainG = gathering("g-main", SyncIds.mainChurchUuid, LocalDate.of(2026, 12, 6))
        val incoming = syncPayload(
            people = listOf(meta(member("p1", "Person"))),
            gatherings = listOf(locG, locMainG),
            attendance = listOf(att("a1", "p1", "g-ext"), att("a2", "p1", "g-main"))
        )
        // Main phone importing a team phone file assigned to Topas Sogod.
        val teamFile = incoming.copy(sourceRole = "TEAM", sourceAssignedLocationUuid = SyncIds.topasSogodUuid)
        val outcome = SyncMerger.merge(
            syncPayload(), teamFile, 1_000L, "MAIN", null, "epoch-1", true
        )
        assertEquals(1, outcome.merged.attendance.size)
        assertEquals(SyncIds.topasSogodUuid, outcome.merged.gatherings.first { it.uuid == outcome.merged.attendance.single().gatheringUuid }.locationUuid)
    }

    @Test
    fun laterFileUsingMergedPersonIdIsRedirectedToSurvivor() {
        val survivor = meta(member("survivor", "Maria Santos"))
        val duplicateTombstone = meta(member("duplicate", "Maria S.")).copy(
            deletedAt = 300L, mergedIntoUuid = "survivor",
            versionVector = VersionVector.encode(mapOf("dev-a" to 2L))
        )
        val g = gathering("g1", SyncIds.mainChurchUuid, LocalDate.of(2026, 12, 6))
        val local = syncPayload(
            people = listOf(survivor, duplicateTombstone),
            gatherings = listOf(g)
        )
        // A stale team file still uses the old duplicate person UUID.
        val incoming = syncPayload(
            people = listOf(meta(member("duplicate", "Maria S."))),
            gatherings = listOf(g),
            attendance = listOf(att("old-att", "duplicate", "g1"))
        )
        val outcome = SyncMerger.merge(local, incoming, 1_000L, "MAIN", null, "epoch-1", true)
        val canonical = SyncIds.attendanceUuid("survivor", "g1")
        assertTrue(outcome.merged.attendance.any { it.uuid == canonical && it.personUuid == "survivor" })
        assertFalse(outcome.merged.people.any { it.uuid == "duplicate" && it.deletedAt == null })
        assertTrue(outcome.summary.redirectedFromMergedPeople > 0)
    }

    @Test
    fun duplicateCandidatesFlagLikelyDuplicates() {
        val people = listOf(
            meta(member("p1", "Maria  Santos")),
            meta(member("p2", "maria santos")),
            meta(member("p3", "Unique Person"))
        )
        val pairs = SyncMerger.duplicateCandidates(people)
        assertEquals(1, pairs.size)
        assertEquals(setOf("p1", "p2"), setOf(pairs[0].first.uuid, pairs[0].second.uuid))
    }

    // ------------------------------------------------- Phase 5/6 reports

    @Test
    fun overallReportFiltersGuestsServingLocationsTypesAndShowsTotals() {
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
            att("a3", "m1", "g-ext", AttendanceRole.SERVING),
            att("a4", "g1", "g-main"),
            att("a5", "m2", "g-prayer")
        )
        val spec = ReportSpec(
            kind = ReportKind.OVERALL, overallPeriod = OverallPeriod.MONTHLY,
            month = YearMonth.of(2026, 12), locationUuids = setOf(SyncIds.mainChurchUuid),
            gatheringTypeUuids = setOf(SyncIds.sundayServiceTypeUuid),
            includeGuests = false, includeServing = false
        )
        val doc = OverallReportBuilder.build(
            spec, people, listOf(morning, afternoon, prayer), listOf(mainLoc, extLoc),
            listOf(sundayType, prayerType), attendance, 0L
        )
        val kpis = doc.sections.filterIsInstance<KpiSection>().first().items.associate { it.label to it.value }
        assertEquals("2", kpis["Total attendance"])
        assertEquals("2", kpis["Unique people"])
        assertEquals("1", kpis["Gatherings"])

        val withGuestsAndServing = OverallReportBuilder.build(
            spec.copy(includeGuests = true, includeServing = true), people,
            listOf(morning, afternoon, prayer), listOf(mainLoc, extLoc),
            listOf(sundayType, prayerType), attendance, 0L
        )
        val k2 = withGuestsAndServing.sections.filterIsInstance<KpiSection>().first().items.associate { it.label to it.value }
        assertEquals("3", k2["Total attendance"])
        assertEquals("3", k2["Unique people"])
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
            includeServing = true,
            overallPeriod = OverallPeriod.CUSTOM,
            startDate = LocalDate.of(2026, 11, 1),
            endDate = LocalDate.of(2026, 11, 30),
            locationUuids = setOf(SyncIds.mainChurchUuid, SyncIds.topasSogodUuid),
            gatheringTypeUuids = setOf(SyncIds.sundayServiceTypeUuid)
        )
        val decoded = ReportPresetCodec.decode(ReportPresetCodec.encode(state))
        assertEquals(ReportFormat.CSV, decoded.format)
        assertTrue(decoded.includeGuests)
        assertTrue(decoded.includeServing)
        assertEquals(OverallPeriod.CUSTOM, decoded.overallPeriod)
        assertEquals(LocalDate.of(2026, 11, 1), decoded.startDate)
        assertEquals(setOf(SyncIds.mainChurchUuid, SyncIds.topasSogodUuid), decoded.locationUuids)
        assertEquals(setOf(SyncIds.sundayServiceTypeUuid), decoded.gatheringTypeUuids)
    }
}
