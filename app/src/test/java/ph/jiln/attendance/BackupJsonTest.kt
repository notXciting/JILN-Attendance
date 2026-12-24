package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import ph.jiln.attendance.data.AccentTheme
import ph.jiln.attendance.data.AppSettings
import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.AttendanceRole
import ph.jiln.attendance.data.BackupException
import ph.jiln.attendance.data.BackupJson
import ph.jiln.attendance.data.BackupPayload
import ph.jiln.attendance.data.BackupFrequency
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.GatheringType
import ph.jiln.attendance.data.Location
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonQrToken
import ph.jiln.attendance.data.PersonStatus
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.data.TextSizeOption
import ph.jiln.attendance.data.ThemeMode

/** R3: the backup file format (v1 conversion and v2 round trip) without Android. */
class BackupJsonTest {

    private val tokenA = "A".repeat(22)
    private val tokenB = "B".repeat(22)

    private fun person(
        uuid: String,
        name: String,
        profile: Profile = Profile.YA,
        secondary: Profile? = null,
        deletedAt: Long? = null,
        mergedInto: String? = null
    ) = Person(
        uuid = uuid, name = name, phone = "0917", profile = profile.code,
        secondaryProfile = secondary?.code, status = PersonStatus.MEMBER.name,
        homeLocationUuid = SyncIds.mainChurchUuid,
        isArchived = false, archivedAt = null,
        createdAt = 100L, updatedAt = 200L, updatedByDevice = "dev-a",
        versionVector = "dev-a:2", deletedAt = deletedAt, mergedIntoUuid = mergedInto
    )

    private fun payload(
        people: List<Person>,
        tokens: List<PersonQrToken> = emptyList(),
        gatherings: List<Gathering> = emptyList(),
        attendance: List<AttendanceRecord> = emptyList()
    ) = BackupPayload(
        version = 2,
        locations = listOf(Location.mainChurch(1L)),
        gatheringTypes = GatheringType.defaults(1L),
        people = people,
        qrTokens = tokens,
        gatherings = gatherings,
        attendance = attendance
    )

    @Test
    fun v2RoundTripKeepsPeopleTokensGatheringsAttendanceAndSettings() {
        val ana = person("p-1", "Ana Reyes", profile = Profile.W, secondary = Profile.FT)
        val old = person("p-2", "Old Person", deletedAt = 123L, mergedInto = "p-1")
        val token = PersonQrToken(token = tokenA, personUuid = "p-1", isPrimary = true, createdAt = 5L)
        val retired = PersonQrToken(token = tokenB, personUuid = "p-1", deletedAt = 77L)
        val gathering = Gathering(
            uuid = "g-1", typeUuid = SyncIds.sundayServiceTypeUuid,
            locationUuid = SyncIds.mainChurchUuid, dateEpochDay = 20_000L,
            title = "Sunday Service", createdAt = 1L, updatedAt = 2L
        )
        val mark = AttendanceRecord(
            uuid = SyncIds.attendanceUuid("p-1", "g-1"), personUuid = "p-1",
            gatheringUuid = "g-1", role = AttendanceRole.ATTENDEE.name,
            createdAt = 1L, updatedAt = 2L
        )
        val settings = AppSettings(
            themeMode = ThemeMode.DARK, accent = AccentTheme.FOREST,
            textSize = TextSizeOption.LARGE, autoBackup = false,
            autoBackupFrequency = BackupFrequency.WEEKLY, keepBackups = 5
        )

        val parsed = BackupJson.parse(
            BackupJson.build(payload(listOf(ana, old), listOf(token, retired), listOf(gathering), listOf(mark)), settings)
        )

        assertEquals(2, parsed.people.size)
        val parsedAna = parsed.people.first { it.uuid == "p-1" }
        assertEquals(Profile.FT, parsedAna.secondaryProfileEnum)
        assertEquals("dev-a:2", parsedAna.versionVector)
        val parsedOld = parsed.people.first { it.uuid == "p-2" }
        assertEquals(123L, parsedOld.deletedAt)
        assertEquals("p-1", parsedOld.mergedIntoUuid)

        // Both the active and the tombstoned (retired card) token survive.
        assertEquals(2, parsed.qrTokens.size)
        assertEquals(77L, parsed.qrTokens.first { it.token == tokenB }.deletedAt)

        assertEquals("g-1", parsed.gatherings.single().uuid)
        assertEquals(AttendanceRole.ATTENDEE, parsed.attendance.single().roleEnum)

        val s = parsed.settings
        assertNotNull(s)
        assertEquals(ThemeMode.DARK, s!!.themeMode)
        assertEquals(AccentTheme.FOREST, s.accent)
        assertEquals(TextSizeOption.LARGE, s.textSize)
        assertEquals(false, s.autoBackup)
        assertEquals(BackupFrequency.WEEKLY, s.autoBackupFrequency)
        assertEquals(5, s.keepBackups)
    }

    @Test
    fun v1BackupConvertsMembersTokensGatheringsAndDeduplicatedAttendance() {
        val v1 = """
            {
              "app": "JILNAttendance", "version": 1, "exportedAt": 42,
              "members": [
                {"id": 1, "name": "Ana Reyes", "profile": "W", "qrToken": "$tokenA"},
                {"id": 2, "name": "Ben Cruz", "manualAge": 40, "gender": "MALE"},
                {"id": 3, "name": "Cora Old", "isArchived": true}
              ],
              "attendance": [
                {"memberId": 1, "date": "2026-12-06"},
                {"memberId": 1, "date": "2026-12-06"},
                {"memberId": 2, "date": "2026-12-06"},
                {"memberId": 2, "date": "2026-12-13"},
                {"memberId": 99, "date": "2026-12-13"},
                {"memberId": 1, "date": "not-a-date"}
              ],
              "settings": {"themeMode": "DARK"}
            }
        """.trimIndent()

        val parsed = BackupJson.parse(v1)
        assertEquals(1, parsed.version)
        assertEquals(3, parsed.people.size)
        // Printed token is kept verbatim; the other members have none yet.
        assertEquals(listOf(tokenA), parsed.qrTokens.map { it.token })
        assertEquals(2, parsed.gatherings.size) // Dec 6 + Dec 13
        assertEquals(3, parsed.attendance.size) // duplicate + unknown member + bad date dropped
        assertEquals(2, parsed.attendance.map { it.personUuid }.toSet().size)
        // Full v3 scaffolding is seeded so the restored data is valid.
        assertEquals(4, parsed.locations.size)
        assertTrue(parsed.locations.any { it.uuid == SyncIds.mainChurchUuid && it.isMainChurch })
        assertEquals(GatheringType.defaults().size, parsed.gatheringTypes.size)
        assertEquals(ThemeMode.DARK, parsed.settings?.themeMode)
        // Attendance points at real gatherings created for its dates.
        val gatheringUuids = parsed.gatherings.map { it.uuid }.toSet()
        assertTrue(parsed.attendance.all { it.gatheringUuid in gatheringUuids })
    }

    @Test
    fun v1WithoutMembersIsRejected() {
        try {
            BackupJson.parse("""{"app":"JILNAttendance","version":1}""")
            fail("expected BackupException")
        } catch (e: BackupException) {
            assertTrue(e.message!!.contains("member"))
        }
    }

    @Test
    fun newerVersionIsRejected() {
        try {
            BackupJson.parse("""{"app":"JILNAttendance","version":99}""")
            fail("expected BackupException")
        } catch (e: BackupException) {
            assertTrue(e.message!!.contains("newer version"))
        }
    }

    @Test
    fun foreignAppAndMalformedJsonAreRejected() {
        try {
            BackupJson.parse("""{"app":"SomeOtherApp","version":2}""")
            fail("expected BackupException")
        } catch (e: BackupException) {
            assertTrue(e.message!!.contains("not created by JILN"))
        }
        try {
            BackupJson.parse("this is not json")
            fail("expected BackupException")
        } catch (e: BackupException) {
            assertTrue(e.message!!.contains("does not look like"))
        }
    }

    @Test
    fun summarizeCountsForBothFormats() {
        val v2 = BackupJson.summarize(
            BackupJson.build(payload(listOf(person("p-1", "Ana"), person("p-2", "Ben").copy(isArchived = true))))
        )
        assertEquals(2, v2.memberCount)
        assertEquals(1, v2.archivedCount)
        assertEquals(2, v2.version)

        val v1 = BackupJson.summarize(
            """{"app":"JILNAttendance","version":1,
                "members":[{"id":1,"name":"Ana","isArchived":true},{"id":2,"name":"Ben"}],
                "attendance":[{"memberId":1,"date":"2026-12-06"}]}"""
        )
        assertEquals(2, v1.memberCount)
        assertEquals(1, v1.archivedCount)
        assertEquals(1, v1.attendanceCount)
        assertEquals(1, v1.version)
    }

    @Test
    fun singleLocationBackupRestoresItsLocationAndData() {
        val topas = Location(uuid = SyncIds.topasSogodUuid, name = "Topas Sogod", isMainChurch = true)
        val parsed = BackupJson.parse(
            BackupJson.build(payload(listOf(person("p-1", "Ana"))).copy(locations = listOf(topas)))
        )
        assertEquals(listOf("Topas Sogod"), parsed.locations.map { it.name })
        assertEquals(1, parsed.people.size)
        assertEquals("Ana", parsed.people.single().name)
    }

    @Test
    fun emptySnapshotHasNoDataWorthBackingUp() {
        // Location + seeded gathering types only (fresh setup / cleared data):
        // automatic backups must skip this so no empty file masquerades as a
        // real backup (restoring one shows the location but zero members).
        val empty = payload(emptyList())
        assertTrue(empty.hasAnyData().not())
    }

    @Test
    fun snapshotWithAnyChurchDataCountsAsData() {
        val ana = person("p-1", "Ana Reyes")
        assertTrue(payload(listOf(ana)).hasAnyData())

        val gathering = Gathering(
            uuid = "g-1", typeUuid = SyncIds.sundayServiceTypeUuid,
            locationUuid = SyncIds.mainChurchUuid, dateEpochDay = 20_000L,
            title = "Sunday Service", createdAt = 1L, updatedAt = 2L
        )
        assertTrue(payload(emptyList(), gatherings = listOf(gathering)).hasAnyData())

        val mark = AttendanceRecord(
            uuid = SyncIds.attendanceUuid("p-1", "g-1"), personUuid = "p-1",
            gatheringUuid = "g-1", createdAt = 1L, updatedAt = 2L
        )
        assertTrue(payload(emptyList(), attendance = listOf(mark)).hasAnyData())
    }

    @Test
    fun missingOptionalSectionsParseAsEmpty() {
        val parsed = BackupJson.parse("""{"app":"JILNAttendance","version":2}""")
        assertTrue(parsed.people.isEmpty())
        assertTrue(parsed.attendance.isEmpty())
        // Main Church is always available after parsing.
        assertTrue(parsed.locations.any { it.uuid == SyncIds.mainChurchUuid })
        assertNull(parsed.settings)
    }
}
