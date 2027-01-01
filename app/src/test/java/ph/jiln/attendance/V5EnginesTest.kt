package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.BackupChecksum
import ph.jiln.attendance.data.BackupException
import ph.jiln.attendance.data.BackupJson
import ph.jiln.attendance.data.BackupPayload
import ph.jiln.attendance.data.CareKind
import ph.jiln.attendance.data.CareRules
import ph.jiln.attendance.data.CareSettings
import ph.jiln.attendance.data.DataIntegrity
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.GatheringType
import ph.jiln.attendance.data.HelpTopics
import ph.jiln.attendance.data.HomeModel
import ph.jiln.attendance.data.IntegritySeverity
import ph.jiln.attendance.data.Location
import ph.jiln.attendance.data.MemberMetrics
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonQrToken
import ph.jiln.attendance.data.PersonStatus
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.QrTokens
import ph.jiln.attendance.data.SearchCatalog
import ph.jiln.attendance.data.SearchCategory
import ph.jiln.attendance.data.SearchEngine
import ph.jiln.attendance.data.SyncIds
import java.time.LocalDate

/** Wave 0/1 pure engines: member metrics, care rules, Home model, search, integrity and backups. */
class V5EnginesTest {

    private val loc = SyncIds.mainChurchUuid

    private fun member(
        uuid: String,
        name: String,
        guest: Boolean = false,
        profile: Profile = Profile.YA,
        birthdate: LocalDate? = null,
        phone: String = "",
        createdAt: Long = 0L,
        archived: Boolean = false,
        deletedAt: Long? = null,
        mergedInto: String? = null
    ) = Person(
        uuid = uuid, name = name, phone = phone,
        birthdateEpochDay = birthdate?.toEpochDay(),
        profile = profile.code,
        status = if (guest) PersonStatus.GUEST.name else PersonStatus.MEMBER.name,
        homeLocationUuid = loc, createdAt = createdAt, updatedAt = createdAt,
        isArchived = archived, deletedAt = deletedAt, mergedIntoUuid = mergedInto
    )

    private fun gathering(uuid: String, date: LocalDate, deletedAt: Long? = null) = Gathering(
        uuid = uuid, typeUuid = SyncIds.sundayServiceTypeUuid, locationUuid = loc,
        dateEpochDay = date.toEpochDay(), title = "Sunday Service",
        createdAt = 0L, updatedAt = 0L, deletedAt = deletedAt
    )

    private fun mark(person: String, gatheringUuid: String, deletedAt: Long? = null) = AttendanceRecord(
        uuid = SyncIds.attendanceUuid(person, gatheringUuid),
        personUuid = person, gatheringUuid = gatheringUuid, createdAt = 0L, updatedAt = 0L,
        deletedAt = deletedAt
    )

    // ------------------------------------------------------------ MemberMetrics

    @Test
    fun recordedGatheringsOnlyCountGatheringsWithActiveMarks() {
        val d1 = LocalDate.of(2026, 3, 1)
        val d2 = LocalDate.of(2026, 3, 8)
        val d3 = LocalDate.of(2026, 3, 15)
        val gatherings = listOf(
            gathering("g1", d1),
            gathering("g2", d2),
            gathering("g3", d3),
            gathering("g4", d3.plusWeeks(1), deletedAt = 5L)
        )
        val attendance = listOf(
            mark("a", "g1"),
            mark("a", "g2", deletedAt = 9L), // removed mark: g2 has no active marks
            mark("a", "g4") // deleted gathering never counts
        )
        val recorded = MemberMetrics.recordedGatherings(gatherings, attendance)
        assertEquals(listOf("g1"), recorded.map { it.uuid })
    }

    @Test
    fun memberSummaryComputesAttendanceRateStreaksAndAbsentStreak() {
        val d = listOf(1, 8, 15, 22).map { LocalDate.of(2026, 3, it) }
        val gatherings = d.mapIndexed { i, date -> gathering("g$i", date) }
        val ana = member("ana", "Ana Reyes")
        val bob = member("bob", "Bob Tan")
        val attendance = listOf(
            mark("ana", "g0"), mark("ana", "g1"), mark("ana", "g3"),
            mark("bob", "g0"), mark("bob", "g1")
        )
        val recorded = MemberMetrics.recordedGatherings(gatherings, attendance)

        val anaSummary = MemberMetrics.forPerson(ana, recorded)
        // g2 has no marks at all, so only g0, g1 and g3 are recorded gatherings.
        assertEquals(3, anaSummary.attendedCount)
        assertEquals(3, anaSummary.possibleCount)
        assertEquals(100, anaSummary.ratePercent)
        assertEquals(3, anaSummary.currentStreak)
        assertEquals(3, anaSummary.longestStreak)
        assertEquals(0, anaSummary.currentAbsentStreak)
        assertEquals(d[3].toEpochDay(), anaSummary.lastAttendedEpochDay)
        assertEquals(3, anaSummary.recent.size)
        assertEquals("g3", anaSummary.recent.first().gatheringUuid)

        val bobSummary = MemberMetrics.forPerson(bob, recorded)
        assertEquals(2, bobSummary.attendedCount)
        assertEquals(3, bobSummary.possibleCount)
        assertEquals(67, bobSummary.ratePercent)
        assertEquals(0, bobSummary.currentStreak)
        assertEquals(2, bobSummary.longestStreak)
        assertEquals(1, bobSummary.currentAbsentStreak)
        assertEquals(1, MemberMetrics.absentStreak(bobSummary))
    }

    @Test
    fun memberJoiningMidwayIsOnlyExpectedFromTheirJoinDate() {
        val d = listOf(1, 8, 15).map { LocalDate.of(2026, 3, it) }
        val gatherings = d.mapIndexed { i, date -> gathering("g$i", date) }
        val joined = d[1].toEpochDay()
        val joinedMillis = d[1].atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
        val carol = member("carol", "Carol Lim", createdAt = joinedMillis)
        val attendance = listOf(mark("carol", "g1"), mark("carol", "g2"))
        val recorded = MemberMetrics.recordedGatherings(gatherings, attendance)
        val summary = MemberMetrics.forPerson(carol, recorded)
        assertEquals(2, summary.possibleCount)
        assertEquals(100, summary.ratePercent)
        assertEquals(0, summary.currentAbsentStreak)
        assertTrue(joined > 0)
    }

    // ---------------------------------------------------------------- CareRules

    @Test
    fun absentMemberWithThreeMissedRecordedSundaysIsFlagged() {
        val d = (1..5).map { LocalDate.of(2026, 3, 1).plusWeeks((it - 1).toLong()) }
        val gatherings = d.mapIndexed { i, date -> gathering("g$i", date) }
        val ana = member("ana", "Ana Reyes")
        // Someone else marked present on g2..g4 so those Sundays count as recorded.
        val bob = member("bob", "Bob Tan")
        val attendance = listOf(
            mark("ana", "g0"), mark("ana", "g1"), // missed g2, g3, g4
            mark("bob", "g2"), mark("bob", "g3"), mark("bob", "g4")
        )
        val items = CareRules.build(d.last(), listOf(ana, bob), gatherings, attendance)
        assertEquals(CareKind.ABSENT_STREAK, items.single().kind)
        assertEquals("ana", items.single().personUuid)
        assertTrue(items.single().detail.contains("Missed 3"))
        assertTrue(items.single().detail.contains("3 weeks ago"))
    }

    @Test
    fun twoMissedSundaysOrNeverAttendedIsNotFlagged() {
        val d = (1..4).map { LocalDate.of(2026, 3, 1).plusWeeks((it - 1).toLong()) }
        val gatherings = d.mapIndexed { i, date -> gathering("g$i", date) }
        val ana = member("ana", "Ana Reyes") // missed only g2, g3 (2 in a row)
        val newcomer = member("new", "New Person") // never attended
        val bob = member("bob", "Bob Tan") // keeps g2 and g3 recorded
        val attendance = listOf(
            mark("ana", "g0"), mark("ana", "g1"),
            mark("bob", "g2"), mark("bob", "g3")
        )
        val items = CareRules.build(d.last(), listOf(ana, newcomer, bob), gatherings, attendance)
        assertTrue(items.none { it.personUuid == "ana" })
        assertTrue(items.none { it.personUuid == "new" })
    }

    @Test
    fun birthdayWithinWindowIsFlaggedAndWrapsTheNewYear() {
        val today = LocalDate.of(2026, 12, 30)
        val person = member("p", "Ana Reyes", birthdate = LocalDate.of(1990, 1, 1))
        val items = CareRules.build(today, listOf(person), emptyList(), emptyList())
        assertEquals(1, items.size)
        assertEquals(CareKind.BIRTHDAY, items.single().kind)
        assertTrue(items.single().title.contains("2 days"))
        // Outside the window: no item.
        assertTrue(CareRules.build(LocalDate.of(2026, 12, 20), listOf(person), emptyList(), emptyList()).isEmpty())
        // Feb 29 is celebrated on Feb 28 in non-leap years.
        val leapling = member("l", "Leap", birthdate = LocalDate.of(2000, 2, 29))
        assertEquals(1, CareRules.daysUntilBirthday(LocalDate.of(2026, 2, 27), leapling.birthdateEpochDay))
        assertEquals(0, CareRules.daysUntilBirthday(LocalDate.of(2028, 2, 29), leapling.birthdateEpochDay))
    }

    @Test
    fun guestsWelcomeReturningAndPromoteRules() {
        val today = LocalDate.of(2026, 4, 20)
        val visits = listOf(
            LocalDate.of(2026, 2, 1), // long ago
            LocalDate.of(2026, 4, 15), // returned after ~10 weeks
            LocalDate.of(2026, 4, 19)
        )
        val gatherings = visits.mapIndexed { i, date -> gathering("g$i", date) }
        val returning = member("g1", "Guest Returning", guest = true, profile = Profile.FT)
        val welcome = member("g2", "Guest New", guest = true, profile = Profile.FT)
        val promoted = member("g3", "Guest Regular", guest = true, profile = Profile.FT)
        val oldOne = member("g4", "Old Visitor", guest = true, profile = Profile.VISIT)
        val attendance = listOf(
            // returning: 2 visits, long gap, recent return -> RETURNING_GUEST
            mark("g1", "g0"), mark("g1", "g1"),
            // welcome: 1 recent visit -> WELCOME_GUEST
            mark("g2", "g2"),
            // promoted: 3 visits -> PROMOTE_CANDIDATE (wins over others)
            mark("g3", "g0"), mark("g3", "g1"), mark("g3", "g2"),
            // old one: one visit 80+ days ago -> nothing
            mark("g4", "g0")
        )
        val items = CareRules.build(today, listOf(returning, welcome, promoted, oldOne), gatherings, attendance)
        val byPerson = items.associateBy { it.personUuid }
        assertEquals(CareKind.RETURNING_GUEST, byPerson.getValue("g1").kind)
        assertEquals(CareKind.WELCOME_GUEST, byPerson.getValue("g2").kind)
        assertEquals(CareKind.PROMOTE_CANDIDATE, byPerson.getValue("g3").kind)
        assertNull(byPerson["g4"])
        // Only the single highest-priority item per person.
        assertEquals(3, items.size)
    }

    @Test
    fun archivedDeletedAndMergedPeopleNeverProduceCareItems() {
        val d = listOf(LocalDate.of(2026, 3, 1), LocalDate.of(2026, 3, 8))
        val gatherings = listOf(gathering("g0", d[0]), gathering("g1", d[1]))
        val people = listOf(
            member("a", "Archived", archived = true, birthdate = d[1]),
            member("d", "Deleted", deletedAt = 4L, birthdate = d[1]),
            member("m", "Merged", birthdate = d[1], mergedInto = "a")
        )
        assertTrue(CareRules.build(d[1], people, gatherings, emptyList()).isEmpty())
    }

    @Test
    fun careItemsAreOrderedByUrgency() {
        val d = (1..4).map { LocalDate.of(2026, 3, 1).plusWeeks((it - 1).toLong()) }
        val gatherings = d.mapIndexed { i, date -> gathering("g$i", date) }
        val absent = member("abs", "Absent One")
        val birthday = member("bday", "Birthday One", birthdate = d[3])
        val guest = member("guest", "Guest One", guest = true, profile = Profile.FT)
        // A steady attender keeps g1..g3 recorded so the absent member has
        // three missed recorded Sundays.
        val steady = member("steady", "Steady One")
        val attendance = listOf(
            mark("abs", "g0"),
            mark("steady", "g1"), mark("steady", "g2"), mark("steady", "g3"),
            mark("guest", "g3")
        )
        val items = CareRules.build(d[3], listOf(absent, birthday, guest, steady), gatherings, attendance)
        assertEquals(listOf(CareKind.ABSENT_STREAK, CareKind.WELCOME_GUEST, CareKind.BIRTHDAY), items.map { it.kind })
    }

    // ---------------------------------------------------------------- HomeModel

    private fun homeLocation() = Location.mainChurch(1L).copy(name = "JILN Nabua")

    @Test
    fun homeModelBuildsThisSundayNextGatheringAndMonthPulse() {
        val today = LocalDate.of(2026, 3, 11) // Wednesday
        val sunday = LocalDate.of(2026, 3, 15)
        val lastSunday = LocalDate.of(2026, 3, 8)
        val gLast = gathering("g-last", lastSunday)
        val gThis = gathering(SyncIds.sundayGatheringUuid(loc, sunday.toEpochDay()), sunday)
        val people = listOf(member("a", "Ana"), member("b", "Bob"), member("g", "Guest", guest = true))
        val attendance = listOf(mark("a", "g-last"), mark("a", gThis.uuid), mark("g", gThis.uuid))
        val snap = HomeModel.build(
            today = today, location = homeLocation(), people = people,
            gatherings = listOf(gLast, gThis), attendance = attendance,
            hasBackupFolder = true, backupFolderName = "SD card"
        )
        assertEquals("JILN Nabua", snap.locationName)
        assertEquals(2, snap.activeMemberCount)
        assertEquals(1, snap.guestCount)
        assertTrue(snap.todayGathering == null)
        // Sunday Service uuid is derived from location + date.
        assertEquals(SyncIds.sundayGatheringUuid(loc, sunday.toEpochDay()), snap.thisSunday.gatheringUuid)
        assertEquals(1, snap.thisSunday.present)
        assertEquals(2, snap.thisSunday.total)
        assertTrue(snap.thisSunday.recorded)
        assertEquals(sunday.toEpochDay(), snap.nextGathering.dateEpochDay)
        assertEquals(5, snap.monthSundays.size) // Mar 1, 8, 15, 22, 29
        assertEquals(1, snap.monthSundays[1].present) // Mar 8
        assertFalse(snap.monthSundays[0].recorded) // Mar 1 untouched
    }

    @Test
    fun homeModelOnSundayPrefersTodayAndFallsBackToNextSundayWithoutGatherings() {
        val sunday = LocalDate.of(2026, 3, 15)
        val snap = HomeModel.build(
            today = sunday, location = homeLocation(), people = listOf(member("a", "Ana")),
            gatherings = emptyList(), attendance = emptyList()
        )
        assertNotNull(snap.todayGathering)
        assertEquals(sunday.toEpochDay(), snap.todayGathering!!.dateEpochDay)
        assertEquals(sunday.toEpochDay(), snap.nextGathering.dateEpochDay)
        assertEquals(0, snap.thisSunday.present)
        assertFalse(snap.thisSunday.recorded)
        // No backup folder yet: checklist incomplete.
        assertFalse(snap.setupComplete)
        val doneIds = snap.setupSteps.filter { it.done }.map { it.id }
        assertEquals(listOf("location", "first-member"), doneIds)
        assertTrue(snap.setupSteps.any { it.id == "backup-folder" && !it.done })
    }

    @Test
    fun homeModelPrefersAnEarlierRealGatheringOverNextSunday() {
        val today = LocalDate.of(2026, 3, 11)
        val prayer = Gathering(
            uuid = "g-prayer", typeUuid = SyncIds.prayerMeetingTypeUuid, locationUuid = loc,
            dateEpochDay = LocalDate.of(2026, 3, 12).toEpochDay(),
            title = "Prayer Meeting", createdAt = 0L, updatedAt = 0L
        )
        val snap = HomeModel.build(today, homeLocation(), listOf(member("a", "Ana")), listOf(prayer), emptyList())
        assertEquals("g-prayer", snap.nextGathering.gatheringUuid)
        assertEquals("Prayer Meeting", snap.nextGathering.title)
    }

    @Test
    fun homeModelCarriesCareItemsAndSetupChecklist() {
        val d = (1..5).map { LocalDate.of(2026, 3, 1).plusWeeks((it - 1).toLong()) }
        val gatherings = d.mapIndexed { i, date -> gathering("g$i", date) }
        val ana = member("ana", "Ana Reyes")
        val bob = member("bob", "Bob Tan")
        val attendance = listOf(
            mark("ana", "g0"), mark("ana", "g1"),
            mark("bob", "g2"), mark("bob", "g3"), mark("bob", "g4")
        )
        val snap = HomeModel.build(d[4], homeLocation(), listOf(ana, bob), gatherings, attendance, hasBackupFolder = true)
        assertEquals(1, snap.careItems.size)
        assertEquals(CareKind.ABSENT_STREAK, snap.careItems.single().kind)
        assertTrue(snap.setupComplete)
    }

    // ------------------------------------------------------------- SearchEngine

    @Test
    fun searchRanksExactAndPrefixMemberNamesHighest() {
        val people = listOf(
            member("p1", "Ana Reyes", phone = "0917 123 4567"),
            member("p2", "Anabelle Cruz"),
            member("p3", "Joanna Reyes"),
            member("p4", "Deleted Ana", deletedAt = 3L)
        )
        val results = SearchEngine.search("ana", people, emptyList(), limit = 50)
        val memberHits = results.filter { it.category == SearchCategory.MEMBER }
        assertEquals(listOf("Ana Reyes", "Anabelle Cruz", "Joanna Reyes"), memberHits.map { it.title })
        assertEquals("member:p1", memberHits.first().actionKey)
        assertTrue(results.none { it.title == "Deleted Ana" })
    }

    @Test
    fun searchFindsMembersByPhoneDigitsAndInitials() {
        val ana = member("p1", "Ana Reyes", phone = "0917 123 4567")
        assertEquals("Ana Reyes", SearchEngine.search("0917", listOf(ana), emptyList()).first().title)
        assertEquals("Ana Reyes", SearchEngine.search("4567", listOf(ana), emptyList()).first().title)
        assertEquals("Ana Reyes", SearchEngine.search("ar", listOf(ana), emptyList()).first().title)
        assertTrue(SearchEngine.search("", listOf(ana), emptyList()).isEmpty())
    }

    @Test
    fun searchMasksThePhoneInResultSubtitleWhenPrivacyModeIsOn() {
        val ana = member("p1", "Ana Reyes", phone = "0917 123 4567")
        val plain = SearchEngine.search("0917", listOf(ana), emptyList()).first()
        assertTrue(plain.subtitle.contains("0917 123 4567"))
        val masked = SearchEngine.search("0917", listOf(ana), emptyList(), maskPhones = true).first()
        assertFalse(masked.subtitle.contains("0917"))
        assertTrue(masked.subtitle.contains("4567"))
        // Search by digits still works while masked.
        assertEquals("Ana Reyes", masked.title)
    }

    @Test
    fun searchFindsGatheringsReportsSettingsAndHelp() {
        val gatheringDate = LocalDate.of(2026, 3, 15)
        val gatherings = listOf(gathering("g1", gatheringDate))
        val reports = listOf(
            SearchCatalog.ReportKindEntry("FOLLOW_UP", "Follow-up / Absentee Report", "Members absent several Sundays in a row.")
        )
        val gatheringHits = SearchEngine.search("Sunday Service", emptyList(), gatherings, reports)
        assertTrue(gatheringHits.any { it.category == SearchCategory.GATHERING && it.actionKey == "gathering:g1" })

        val reportHits = SearchEngine.search("absentee", emptyList(), emptyList(), reports)
        assertTrue(reportHits.any { it.category == SearchCategory.REPORT && it.actionKey == "report:FOLLOW_UP" })

        val settingsHits = SearchEngine.search("appearance", emptyList(), emptyList(), reports)
        assertTrue(settingsHits.any { it.category == SearchCategory.SETTING && it.actionKey == "settings:appearance" })

        val helpHits = SearchEngine.search("password", emptyList(), emptyList(), reports)
        assertTrue(helpHits.any { it.category == SearchCategory.HELP && it.actionKey.startsWith("help:") })
        assertEquals(HelpTopics.all.size, HelpTopics.all.map { it.id }.toSet().size)
    }

    // ------------------------------------------------------------- DataIntegrity

    private fun token(person: String, value: String, primary: Boolean = true, deletedAt: Long? = null) =
        PersonQrToken(token = value, personUuid = person, isPrimary = primary, createdAt = 0L, updatedAt = 0L, deletedAt = deletedAt)

    private val validTokenA = QrTokens.generate()
    private val validTokenB = QrTokens.generate()
    private val validTokenC = QrTokens.generate()
    private val validTokenD = QrTokens.generate()

    @Test
    fun healthySnapshotHasNoIssues() {
        val people = listOf(member("a", "Ana Reyes"))
        val tokens = listOf(token("a", validTokenA))
        val gatherings = listOf(gathering("g1", LocalDate.of(2026, 3, 1)))
        val attendance = listOf(mark("a", "g1"))
        val issues = DataIntegrity.inspect(
            locations = listOf(homeLocation()),
            types = GatheringType.defaults(1L),
            people = people, tokens = tokens, gatherings = gatherings, attendance = attendance
        )
        assertTrue(issues.toString(), issues.isEmpty())
        assertTrue(DataIntegrity.isHealthy(issues))
    }

    @Test
    fun integrityFindsDanglingAttendanceMissingTokensDuplicatesAndMultiplePrimaries() {
        val people = listOf(
            member("a", "Ana Reyes"),
            member("a2", "ana reyes "),
            member("b", "Bob Tan")
        )
        val tokens = listOf(
            token("a", validTokenA), token("a", validTokenB), // two primaries
            token("a2", validTokenC), // the duplicate has a healthy token
            token("ghost", validTokenD) // orphan token (person missing)
        )
        val gatherings = listOf(gathering("g1", LocalDate.of(2026, 3, 1)))
        val attendance = listOf(
            mark("a", "g1"),
            mark("nobody", "g1"),       // dangling person
            mark("a", "missing-gathering") // dangling gathering
        )
        val issues = DataIntegrity.inspect(
            locations = listOf(homeLocation()), types = GatheringType.defaults(1L),
            people = people, tokens = tokens, gatherings = gatherings, attendance = attendance
        )
        val codes = issues.map { it.code }.toSet()
        assertTrue(codes.contains("attendance_dangling_person"))
        assertTrue(codes.contains("attendance_dangling_gathering"))
        assertTrue(codes.contains("person_missing_token")) // Bob has no token
        assertTrue(codes.contains("person_multiple_primary_tokens"))
        assertTrue(codes.contains("token_orphaned"))
        assertTrue(codes.contains("duplicate_member_names"))
        assertFalse(DataIntegrity.isHealthy(issues))
        // Errors sort before warnings and infos.
        val firstRank = issues.first().severity.rank
        assertEquals(IntegritySeverity.ERROR.rank, firstRank)
        val missing = issues.first { it.code == "person_missing_token" }
        assertEquals(listOf("Bob Tan"), missing.sampleNames)
    }

    // --------------------------------------------------------------- Backups v5

    private fun payload(): BackupPayload {
        val token = QrTokens.generate()
        return BackupPayload(
            version = 2,
            locations = listOf(homeLocation()),
            gatheringTypes = GatheringType.defaults(1L),
            people = listOf(member("p1", "Ana Reyes", phone = "0917 123 4567", birthdate = LocalDate.of(1995, 6, 1))),
            qrTokens = listOf(PersonQrToken(token = token, personUuid = "p1", isPrimary = true, createdAt = 5L, updatedAt = 6L)),
            gatherings = listOf(gathering("g1", LocalDate.of(2026, 3, 1))),
            attendance = listOf(mark("p1", "g1"))
        )
    }

    @Test
    fun backupBuildAddsVerifiableChecksumAndRoundTrips() {
        val json = BackupJson.build(payload())
        assertTrue(json.contains("\"${BackupChecksum.KEY}\": \"${BackupChecksum.PREFIX}"))
        val parsed = BackupJson.parse(json)
        assertNotNull(parsed.checksum)
        assertEquals("Ana Reyes", parsed.people.single().name)
        assertTrue(parsed.checksum!!.startsWith(BackupChecksum.PREFIX))
        // Building again from the parsed data produces a fresh, valid document
        // whose own checksum matches it (timestamps differ between builds).
        val rebuilt = BackupJson.build(parsed.copy(checksum = null))
        val rebuiltChecksum = BackupJson.parse(rebuilt).checksum
        assertNotNull(rebuiltChecksum)
        assertTrue(rebuiltChecksum!!.startsWith(BackupChecksum.PREFIX))
        assertTrue(rebuiltChecksum != parsed.checksum) // exportedAt changed
    }

    @Test
    fun tamperedBackupFailsItsIntegrityCheck() {
        val json = BackupJson.build(payload())
        val tampered = json.replace("Ana Reyes", "Ana Ryes")
        assertFalse(tampered == json)
        try {
            BackupJson.parse(tampered)
            fail("Expected integrity failure")
        } catch (e: BackupException) {
            assertTrue(e.message!!.contains("integrity check"))
        }
    }

    @Test
    fun olderBackupWithoutChecksumStillRestores() {
        val json = BackupJson.build(payload())
        val legacy = json.replace(Regex(""",\s*"checksum":\s*"sha256:[0-9a-f]+""""), "")
        assertFalse(legacy.contains("checksum"))
        val parsed = BackupJson.parse(legacy)
        assertNull(parsed.checksum)
        assertEquals("Ana Reyes", parsed.people.single().name)
    }
}
