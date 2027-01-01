package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AttendanceMethod
import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.AttendanceSession
import ph.jiln.attendance.data.AttendanceStatus
import ph.jiln.attendance.data.BackupJson
import ph.jiln.attendance.data.BackupPayload
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.GatheringType
import ph.jiln.attendance.data.Location
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonStatus
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.report.GlossaryEntry
import ph.jiln.attendance.report.KpiSection
import ph.jiln.attendance.report.OverallPeriod
import ph.jiln.attendance.report.OverallReportBuilder
import ph.jiln.attendance.report.ParagraphSection
import ph.jiln.attendance.report.ReportBuilder
import ph.jiln.attendance.report.ReportDocument
import ph.jiln.attendance.report.ReportExtras
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportSpec
import ph.jiln.attendance.report.TableSection
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneId

/** Attendance 2.0 (schema v4): status, method, walk-ins and session summary. */
class V5AttendanceTest {

    private val loc = SyncIds.mainChurchUuid

    private fun person(
        uuid: String,
        name: String,
        guest: Boolean = false,
        profile: Profile = Profile.YA,
        secondary: Profile? = null,
        archived: Boolean = false,
        deletedAt: Long? = null
    ) = Person(
        uuid = uuid, name = name, phone = "0917",
        profile = profile.code, secondaryProfile = secondary?.code,
        status = if (guest) PersonStatus.GUEST.name else PersonStatus.MEMBER.name,
        homeLocationUuid = loc, isArchived = archived, archivedAt = if (archived) 1L else null,
        createdAt = 0L, updatedAt = 0L, deletedAt = deletedAt
    )

    private fun gathering(uuid: String, date: LocalDate, walkIns: Int = 0) = Gathering(
        uuid = uuid, typeUuid = SyncIds.sundayServiceTypeUuid, locationUuid = loc,
        dateEpochDay = date.toEpochDay(), title = "Sunday Service",
        walkInCount = walkIns, createdAt = 0L, updatedAt = 0L
    )

    private fun mark(
        personUuid: String,
        gatheringUuid: String,
        status: AttendanceStatus = AttendanceStatus.PRESENT,
        checkedInAt: Long? = null,
        method: AttendanceMethod = AttendanceMethod.MANUAL,
        note: String? = null,
        deletedAt: Long? = null
    ) = AttendanceRecord(
        uuid = SyncIds.attendanceUuid(personUuid, gatheringUuid),
        personUuid = personUuid, gatheringUuid = gatheringUuid,
        status = status.name, checkedInAt = checkedInAt, method = method.name,
        note = note, createdAt = 0L, updatedAt = 0L, deletedAt = deletedAt
    )

    // ------------------------------------------------------------ enums

    @Test
    fun unknownStatusAndMethodDecodeAsOldDefaults() {
        assertEquals(AttendanceStatus.PRESENT, AttendanceStatus.fromName(null))
        assertEquals(AttendanceStatus.PRESENT, AttendanceStatus.fromName(""))
        assertEquals(AttendanceStatus.PRESENT, AttendanceStatus.fromName("SERVING"))
        assertEquals(AttendanceStatus.ABSENT, AttendanceStatus.fromName("ABSENT"))
        assertEquals(AttendanceStatus.ABSENT, AttendanceStatus.fromName(" absent "))
        // Legacy rows saved before Absent replaced Excused keep working.
        assertEquals(AttendanceStatus.ABSENT, AttendanceStatus.fromName(" excused "))
        assertEquals(AttendanceStatus.ABSENT, AttendanceStatus.fromName("EXCUSED"))
        assertEquals(AttendanceMethod.MANUAL, AttendanceMethod.fromName(null))
        assertEquals(AttendanceMethod.MANUAL, AttendanceMethod.fromName("nonsense"))
        assertEquals(AttendanceMethod.QR, AttendanceMethod.fromName("qr"))
        assertEquals(AttendanceMethod.KIOSK, AttendanceMethod.fromName("KIOSK"))
    }

    @Test
    fun absentRowIsActiveButNotPresentAndNeverDeleted() {
        val present = mark("a", "g1")
        val absent = mark("a", "g1", status = AttendanceStatus.ABSENT, note = "travel")
        val removed = mark("a", "g1", deletedAt = 5L)
        assertTrue(present.isPresent)
        assertFalse(absent.isPresent)
        assertEquals(AttendanceStatus.ABSENT, absent.statusEnum)
        assertFalse(absent.isDeleted)
        assertFalse(removed.isPresent)
        assertEquals("travel", absent.note)
        assertEquals(AttendanceMethod.MANUAL, present.methodEnum)
    }

    @Test
    fun legacyExcusedRowReadsAsAbsent() {
        val legacy = AttendanceRecord(
            uuid = SyncIds.attendanceUuid("a", "g1"), personUuid = "a", gatheringUuid = "g1",
            status = "EXCUSED", note = "travel", createdAt = 0L, updatedAt = 0L
        )
        assertEquals(AttendanceStatus.ABSENT, legacy.statusEnum)
        assertFalse(legacy.isPresent)
        assertFalse(legacy.isDeleted)
        assertEquals("travel", legacy.note)
    }

    // ------------------------------------------------------------ session summary

    @Test
    fun sessionSummaryCountsPresentAbsentGuestsAndWalkIns() {
        val people = listOf(
            person("m1", "Ana"),
            person("m2", "Ben"),
            person("m3", "Cora"),
            person("m4", "Dan"),
            person("g1", "First Timer", guest = true, profile = Profile.KKB, secondary = Profile.FT),
            person("g2", "Visitor", guest = true, profile = Profile.M, secondary = Profile.VISIT),
            person("arch", "Archived", archived = true)
        )
        val records = listOf(
            mark("m1", "g1"),
            mark("m2", "g1", status = AttendanceStatus.ABSENT),
            mark("m3", "g1", status = AttendanceStatus.ABSENT, deletedAt = 9L), // removed row: ignored
            mark("g1", "g1", method = AttendanceMethod.QR, checkedInAt = 10L),
            mark("g2", "g1", method = AttendanceMethod.QR, checkedInAt = 11L),
            mark("arch", "g1"), // archived member: ignored
            mark("m4", "other") // different gathering: ignored
        )
        val s = AttendanceSession.summarize(people, records, "g1", walkInCount = 3)
        assertEquals(1, s.presentMembers) // Ana
        assertEquals(3, s.absentMembers) // Ben, Cora + Dan
        assertEquals(2, s.presentGuests)
        assertEquals(1, s.firstTimersPresent)
        assertEquals(1, s.visitorsPresent)
        assertEquals(3, s.walkInCount)
        assertEquals(3, s.namedPresent)
        assertEquals(6, s.totalPresent)
    }

    @Test
    fun sessionSummaryWithoutWalkInsAndEmptyGathering() {
        val empty = AttendanceSession.summarize(emptyList(), emptyList(), "g1", walkInCount = -4)
        assertEquals(0, empty.presentMembers)
        assertEquals(0, empty.absentMembers)
        assertEquals(0, empty.walkInCount)
        assertEquals(0, empty.totalPresent)
    }

    @Test
    fun checkedInTimeAndActionLabels() {
        val noon = LocalDate.of(2026, 12, 13).atTime(10, 42)
            .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        assertEquals("10:42 AM", AttendanceSession.formatCheckedInTime(noon))
        assertNull(AttendanceSession.formatCheckedInTime(null))
        assertNull(AttendanceSession.formatCheckedInTime(0L))
        assertEquals("Not marked", AttendanceSession.actionLabel(null))
        assertEquals("Present", AttendanceSession.actionLabel(AttendanceStatus.PRESENT))
        assertEquals("Absent", AttendanceSession.actionLabel(AttendanceStatus.ABSENT))
        assertEquals("3 marked present", AttendanceSession.bulkConfirmation(3, AttendanceStatus.PRESENT))
        assertEquals("3 marked absent", AttendanceSession.bulkConfirmation(3, AttendanceStatus.ABSENT))
        assertEquals("marked present", AttendanceSession.undoLabel(1, AttendanceStatus.PRESENT))
        assertEquals("marked absent", AttendanceSession.undoLabel(1, AttendanceStatus.ABSENT))
        assertEquals("4 unmarked", AttendanceSession.undoLabel(4, null))
    }

    // ------------------------------------------------------------ backup round trip

    private fun backupPayload(records: List<AttendanceRecord>, gatherings: List<Gathering>) = BackupPayload(
        version = 2,
        locations = listOf(Location.mainChurch(1L)),
        gatheringTypes = GatheringType.defaults(1L),
        people = listOf(person("p-1", "Ana")),
        qrTokens = emptyList(),
        gatherings = gatherings,
        attendance = records
    )

    @Test
    fun backupRoundTripKeepsStatusCheckInMethodNoteAndWalkIns() {
        val date = LocalDate.of(2026, 12, 6)
        val g = gathering("g1", date, walkIns = 7)
        val r = mark(
            "p-1", "g1", status = AttendanceStatus.ABSENT, checkedInAt = 1_700_000_000_000L,
            method = AttendanceMethod.QR, note = "On vacation"
        )
        val parsed = BackupJson.parse(BackupJson.build(backupPayload(listOf(r), listOf(g))))
        val pg = parsed.gatherings.single()
        val pr = parsed.attendance.single()
        assertEquals(7, pg.walkInCount)
        assertEquals(AttendanceStatus.ABSENT, pr.statusEnum)
        assertEquals(1_700_000_000_000L, pr.checkedInAt)
        assertEquals(AttendanceMethod.QR, pr.methodEnum)
        assertEquals("On vacation", pr.note)
        assertFalse(pr.isPresent)
    }

    @Test
    fun legacyExcusedStatusInBackupReadsAsAbsent() {
        val legacy = """
            {"app":"JILNAttendance","version":2,"exportedAt":1,
             "locations":[{"uuid":"${SyncIds.mainChurchUuid}","name":"Main Church","isMainChurch":true}],
             "people":[{"uuid":"p-1","name":"Ana","profile":"YA","status":"MEMBER"}],
             "gatherings":[{"uuid":"g1","typeUuid":"${SyncIds.sundayServiceTypeUuid}",
               "locationUuid":"${SyncIds.mainChurchUuid}","date":"2026-12-06","title":"Sunday Service"}],
             "attendance":[{"uuid":"${SyncIds.attendanceUuid("p-1", "g1")}","personUuid":"p-1",
               "gatheringUuid":"g1","role":"ATTENDEE","status":"EXCUSED","note":"travel",
               "createdAt":1,"updatedAt":2}]}
        """.trimIndent()
        val parsed = BackupJson.parse(legacy)
        val r = parsed.attendance.single()
        assertEquals(AttendanceStatus.ABSENT, r.statusEnum)
        assertFalse(r.isPresent)
        assertEquals("travel", r.note)
    }

    @Test
    fun backupWithoutV4FieldsDecodesToOldDefaults() {
        val legacy = """
            {"app":"JILNAttendance","version":2,"exportedAt":1,
             "locations":[{"uuid":"${SyncIds.mainChurchUuid}","name":"Main Church","isMainChurch":true}],
             "people":[{"uuid":"p-1","name":"Ana","profile":"YA","status":"MEMBER"}],
             "gatherings":[{"uuid":"g1","typeUuid":"${SyncIds.sundayServiceTypeUuid}",
               "locationUuid":"${SyncIds.mainChurchUuid}","date":"2026-12-06","title":"Sunday Service"}],
             "attendance":[{"uuid":"${SyncIds.attendanceUuid("p-1", "g1")}","personUuid":"p-1",
               "gatheringUuid":"g1","role":"ATTENDEE","createdAt":1,"updatedAt":2}]}
        """.trimIndent()
        val parsed = BackupJson.parse(legacy)
        assertEquals(0, parsed.gatherings.single().walkInCount)
        val r = parsed.attendance.single()
        assertEquals(AttendanceStatus.PRESENT, r.statusEnum)
        assertEquals(AttendanceMethod.MANUAL, r.methodEnum)
        assertNull(r.checkedInAt)
        assertNull(r.note)
        assertTrue(r.isPresent)
    }

    // ------------------------------------------------------------ Overall report

    private fun spec(month: YearMonth) = ReportSpec(
        kind = ReportKind.OVERALL, overallPeriod = OverallPeriod.MONTHLY,
        month = month, asOf = LocalDate.of(2026, 12, 22), locationLabel = "Main Church"
    )

    private fun build(
        month: YearMonth,
        people: List<Person>,
        gatherings: List<Gathering>,
        attendance: List<AttendanceRecord>
    ): ReportDocument = OverallReportBuilder.build(
        spec = spec(month),
        people = people,
        gatherings = gatherings,
        locations = listOf(Location.mainChurch(1L)),
        types = GatheringType.defaults(1L),
        attendance = attendance,
        generatedAtMillis = 0L
    )

    private fun kpis(doc: ReportDocument): Map<String, String> =
        doc.sections.filterIsInstance<KpiSection>().first().items.associate { it.label to it.value }

    private fun glossary(doc: ReportDocument): List<GlossaryEntry> = doc.glossary

    @Test
    fun overallReportIsUnchangedWhenOnlyStatusDefaultsExist() {
        val dec = YearMonth.of(2026, 12)
        val g1 = gathering("g1", LocalDate.of(2026, 12, 6))
        val g2 = gathering("g2", LocalDate.of(2026, 12, 13))
        val people = listOf(person("p-1", "Ana"), person("p-2", "Ben"))
        val marks = listOf(mark("p-1", "g1"), mark("p-2", "g1"), mark("p-1", "g2"))
        val doc = build(dec, people, listOf(g1, g2), marks)
        val k = kpis(doc)
        assertEquals("3", k["Total attendance"])
        assertEquals("2", k["Unique people"])
        assertEquals("2", k["Gatherings"])
        assertEquals("1.5", k["Average per gathering"])
        assertFalse(k.containsKey("Excused"))
        assertFalse(k.containsKey("Walk-ins"))
        assertTrue(glossary(doc).none { it.term == "Excused" || it.term == "Walk-ins" })
    }

    @Test
    fun absentRowsAreNeverPresentAndHaveNoExcusedKpiOrGlossary() {
        val dec = YearMonth.of(2026, 12)
        val g1 = gathering("g1", LocalDate.of(2026, 12, 6))
        val people = listOf(person("p-1", "Ana"), person("p-2", "Ben"), person("p-3", "Cora"))
        val marks = listOf(
            mark("p-1", "g1"),
            mark("p-2", "g1", status = AttendanceStatus.ABSENT, note = "sick"),
            mark("p-3", "g1", deletedAt = 4L) // removed mark: not present either
        )
        val doc = build(dec, people, listOf(g1), marks)
        val k = kpis(doc)
        assertEquals("1", k["Total attendance"])
        assertEquals("1", k["Unique people"])
        assertFalse(k.containsKey("Excused"))
        assertFalse(k.containsKey("Walk-ins"))
        val table = doc.sections.filterIsInstance<TableSection>().first { it.title == "By month" }
        assertEquals("1", table.rows.single()[1])
        assertTrue(glossary(doc).none { it.term == "Excused" })
        assertTrue(glossary(doc).none { it.term == "Walk-ins" })
    }

    @Test
    fun walkInsShowAsTheirOwnKpiAndNeverAddToAttendance() {
        val dec = YearMonth.of(2026, 12)
        val g1 = gathering("g1", LocalDate.of(2026, 12, 6), walkIns = 5)
        val g2 = gathering("g2", LocalDate.of(2026, 12, 13))
        val people = listOf(person("p-1", "Ana"), person("p-2", "Ben"))
        val marks = listOf(mark("p-1", "g1"), mark("p-2", "g1"), mark("p-1", "g2"))
        val doc = build(dec, people, listOf(g1, g2), marks)
        val k = kpis(doc)
        assertEquals("3", k["Total attendance"])
        assertEquals("2", k["Unique people"])
        assertEquals("5", k["Walk-ins"])
        assertFalse(k.containsKey("Excused"))
        assertTrue(glossary(doc).any { it.term == "Walk-ins" })
    }

    @Test
    fun walkInsOnGatheringsWithoutMarksDoNotCreateReportRows() {
        val dec = YearMonth.of(2026, 12)
        val g1 = gathering("g1", LocalDate.of(2026, 12, 6), walkIns = 4)
        val doc = build(dec, listOf(person("p-1", "Ana")), listOf(g1), emptyList())
        val k = kpis(doc)
        assertEquals("0", k["Total attendance"])
        // The gathering has no marks, so it is not a recorded gathering and its
        // walk-ins are not counted (same set of gatherings as every other KPI).
        assertFalse(k.containsKey("Walk-ins"))
    }

    // ------------------------------------------------------------ classic reports

    private val dec = YearMonth.of(2026, 12)
    private val dec13 = LocalDate.of(2026, 12, 13)
    private val today = LocalDate.of(2026, 12, 22)

    private fun classic(
        kind: ReportKind,
        members: List<Person>,
        attendance: List<ph.jiln.attendance.data.LegacyAttendance>,
        extras: ReportExtras = ReportExtras()
    ): ReportDocument = ReportBuilder.build(
        ReportSpec(kind = kind, month = dec, sunday = dec13, asOf = today, locationLabel = "Main Church"),
        members, attendance, today = today, generatedAtMillis = 0L, extras = extras
    )

    private fun table(doc: ReportDocument, title: String): TableSection =
        doc.sections.filterIsInstance<TableSection>().first { it.title == title }

    @Test
    fun monthlySummaryWithoutExtrasHasNoExcusedOrWalkInColumns() {
        val members = listOf(person("p-1", "Ana"), person("p-2", "Ben"), person("p-3", "Cora"))
        val attendance = listOf(
            ph.jiln.attendance.data.LegacyAttendance("p-1", dec13.toEpochDay()),
            ph.jiln.attendance.data.LegacyAttendance("p-3", dec13.toEpochDay())
        )
        val doc = classic(ReportKind.MONTHLY_SUMMARY, members, attendance)
        val k = kpis(doc)
        assertEquals("67%", k["Attendance rate"])
        assertFalse(k.containsKey("Excused"))
        assertFalse(k.containsKey("Walk-ins"))
        val sundayTable = table(doc, "Sunday by Sunday")
        assertFalse(sundayTable.headers.contains("Excused"))
        assertEquals(6, sundayTable.headers.size)
        assertTrue(sundayTable.rows.all { it.size == 6 })
        assertTrue(doc.glossary.none { it.term == "Excused" || it.term == "Walk-ins" })
    }

    @Test
    fun monthlySummaryShowsWalkInsWhenCountedAndNeverAnExcusedColumn() {
        val members = listOf(person("p-1", "Ana"), person("p-2", "Ben"), person("p-3", "Cora"))
        val attendance = listOf(
            ph.jiln.attendance.data.LegacyAttendance("p-1", dec13.toEpochDay()),
            ph.jiln.attendance.data.LegacyAttendance("p-3", dec13.toEpochDay())
        )
        val extras = ReportExtras(
            walkInsByDay = mapOf(dec13.toEpochDay() to 3)
        )
        val doc = classic(ReportKind.MONTHLY_SUMMARY, members, attendance, extras)
        val k = kpis(doc)
        assertEquals("67%", k["Attendance rate"])
        assertFalse(k.containsKey("Excused"))
        assertEquals("3", k["Walk-ins"])
        val sundayTable = table(doc, "Sunday by Sunday")
        assertFalse(sundayTable.headers.contains("Excused"))
        assertEquals(6, sundayTable.headers.size)
        assertTrue(sundayTable.rows.all { it.size == 6 })
        val row = sundayTable.rows.first { it[0].contains("December 13") }
        assertEquals("2", row[sundayTable.headers.indexOf("Present")])
        assertEquals("1", row[sundayTable.headers.indexOf("Absent")])
        assertTrue(doc.glossary.none { it.term == "Excused" })
        assertTrue(doc.glossary.any { it.term == "Walk-ins" })
    }

    @Test
    fun sundayServiceWithoutExtrasIsUnchanged() {
        val members = listOf(person("p-1", "Ana"), person("p-2", "Ben"), person("p-3", "Cora"))
        val attendance = listOf(ph.jiln.attendance.data.LegacyAttendance("p-1", dec13.toEpochDay()))
        val doc = classic(ReportKind.SUNDAY_SERVICE, members, attendance)
        val k = kpis(doc)
        assertEquals("1", k["Present"])
        assertEquals("2", k["Absent"])
        assertEquals("33%", k["Attendance rate"])
        assertFalse(k.containsKey("Excused"))
        assertFalse(k.containsKey("Walk-ins"))
        assertEquals(2, table(doc, "Absent members (follow-up list)").rows.size)
        assertTrue(doc.glossary.none { it.term == "Excused" || it.term == "Walk-ins" })
    }

    @Test
    fun sundayServiceCountsAllUnmarkedMembersAsAbsentAndShowsWalkIns() {
        val members = listOf(person("p-1", "Ana"), person("p-2", "Ben"), person("p-3", "Cora"))
        val attendance = listOf(ph.jiln.attendance.data.LegacyAttendance("p-1", dec13.toEpochDay()))
        val extras = ReportExtras(
            walkInsByDay = mapOf(dec13.toEpochDay() to 4)
        )
        val doc = classic(ReportKind.SUNDAY_SERVICE, members, attendance, extras)
        val k = kpis(doc)
        assertEquals("1", k["Present"])
        assertEquals("2", k["Absent"])
        assertEquals("4", k["Walk-ins"])
        assertEquals("33%", k["Attendance rate"])
        assertFalse(k.containsKey("Excused"))
        val absentTable = table(doc, "Absent members (follow-up list)")
        assertEquals(listOf("Ben", "Cora"), absentTable.rows.map { it[0] })
        assertTrue(doc.sections.filterIsInstance<ParagraphSection>().any { it.text.contains("Walk-ins") && it.text.contains("4") })
        assertTrue(doc.glossary.none { it.term == "Excused" })
        assertTrue(doc.glossary.any { it.term == "Walk-ins" })
        assertTrue(doc.footnotes.none { it.contains("Excused") })
    }
}
