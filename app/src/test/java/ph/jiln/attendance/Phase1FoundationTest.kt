package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AttendanceRole
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.Gender
import ph.jiln.attendance.data.LegacyAttendance
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonQrToken
import ph.jiln.attendance.data.PersonStatus
import ph.jiln.attendance.data.Profile
import ph.jiln.attendance.data.ProfileRules
import ph.jiln.attendance.data.QrTokens
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.data.VersionMerge
import ph.jiln.attendance.data.VersionVector
import ph.jiln.attendance.data.VersionedMeta
import java.time.LocalDate

class Phase1FoundationTest {

    private val today = LocalDate.of(2026, 12, 20)
    private val tokenA = "A".repeat(22)

    // ------------------------------------------------------------- SyncIds

    @Test
    fun deterministicIdsAreStableAcrossCalls() {
        assertEquals(SyncIds.mainChurchUuid, SyncIds.mainChurchUuid)
        assertEquals(SyncIds.sundayServiceTypeUuid, SyncIds.sundayServiceTypeUuid)
        val date = LocalDate.of(2026, 12, 6).toEpochDay()
        assertEquals(
            SyncIds.sundayGatheringUuid(SyncIds.mainChurchUuid, date),
            SyncIds.sundayGatheringUuid(SyncIds.mainChurchUuid, date)
        )
        assertEquals(
            SyncIds.attendanceUuid("person-1", "gathering-1"),
            SyncIds.attendanceUuid("person-1", "gathering-1")
        )
    }

    @Test
    fun differentLocationsDatesAndPeopleGiveDifferentIds() {
        val date = LocalDate.of(2026, 12, 6).toEpochDay()
        val otherDate = LocalDate.of(2026, 12, 13).toEpochDay()
        assertNotEquals(
            SyncIds.sundayGatheringUuid(SyncIds.mainChurchUuid, date),
            SyncIds.sundayGatheringUuid(SyncIds.topasSogodUuid, date)
        )
        assertNotEquals(
            SyncIds.sundayGatheringUuid(SyncIds.mainChurchUuid, date),
            SyncIds.sundayGatheringUuid(SyncIds.mainChurchUuid, otherDate)
        )
        assertNotEquals(
            SyncIds.attendanceUuid("person-1", "gathering-1"),
            SyncIds.attendanceUuid("person-2", "gathering-1")
        )
        assertNotEquals(
            SyncIds.attendanceUuid("person-1", "gathering-1"),
            SyncIds.attendanceUuid("person-1", "gathering-2")
        )
    }

    @Test
    fun firstSundayServiceIsCanonicalAndAdditionalIsRandom() {
        val date = LocalDate.of(2026, 12, 6).toEpochDay()
        val loc = SyncIds.mainChurchUuid
        val canonical = SyncIds.sundayGatheringUuid(loc, date)
        assertEquals(
            canonical,
            SyncIds.uuidForSundayGathering(null, null, null, loc, date, canonicalOccupiedByOther = false)
        )
        assertNotEquals(
            canonical,
            SyncIds.uuidForSundayGathering(null, null, null, loc, date, canonicalOccupiedByOther = true)
        )
    }

    @Test
    fun editingCanonicalGatheringWithoutMovingKeepsItsId() {
        val date = LocalDate.of(2026, 12, 6).toEpochDay()
        val loc = SyncIds.mainChurchUuid
        val canonical = SyncIds.sundayGatheringUuid(loc, date)
        assertEquals(
            canonical,
            SyncIds.uuidForSundayGathering(canonical, loc, date, loc, date, canonicalOccupiedByOther = true)
        )
    }

    @Test
    fun movingCanonicalGatheringToAnotherDateFreesOldIdAndUsesRandomId() {
        val oldDate = LocalDate.of(2026, 12, 6).toEpochDay()
        val newDate = LocalDate.of(2026, 12, 13).toEpochDay()
        val loc = SyncIds.mainChurchUuid
        val canonical = SyncIds.sundayGatheringUuid(loc, oldDate)
        val moved = SyncIds.uuidForSundayGathering(
            existingUuid = canonical,
            existingLocationUuid = loc,
            existingDateEpochDay = oldDate,
            locationUuid = loc,
            dateEpochDay = newDate,
            canonicalOccupiedByOther = false
        ) { "random-moved-id" }
        assertEquals("random-moved-id", moved)
        assertNotEquals(canonical, moved)
        // The old canonical slot is free for a new first service that day.
        assertEquals(
            canonical,
            SyncIds.uuidForSundayGathering(null, null, null, loc, oldDate, canonicalOccupiedByOther = false)
        )
    }

    @Test
    fun movingCanonicalGatheringToAnotherLocationUsesRandomId() {
        val date = LocalDate.of(2026, 12, 6).toEpochDay()
        val canonical = SyncIds.sundayGatheringUuid(SyncIds.mainChurchUuid, date)
        val moved = SyncIds.uuidForSundayGathering(
            existingUuid = canonical,
            existingLocationUuid = SyncIds.mainChurchUuid,
            existingDateEpochDay = date,
            locationUuid = SyncIds.topasSogodUuid,
            dateEpochDay = date,
            canonicalOccupiedByOther = false
        ) { "random-other-location" }
        assertEquals("random-other-location", moved)
        assertNotEquals(canonical, moved)
    }

    @Test
    fun movedCanonicalGatheringNeverOverwritesOccupyingService() {
        val date = LocalDate.of(2026, 12, 6).toEpochDay()
        val loc = SyncIds.mainChurchUuid
        val occupying = SyncIds.sundayGatheringUuid(loc, date)
        // Trying to move another gathering onto the occupied canonical slot
        // must not reuse the occupying ID.
        val result = SyncIds.uuidForSundayGathering(
            existingUuid = "some-random",
            existingLocationUuid = loc,
            existingDateEpochDay = date - 7,
            locationUuid = loc,
            dateEpochDay = date,
            canonicalOccupiedByOther = true
        ) { "fresh-random" }
        assertEquals("fresh-random", result)
        assertNotEquals(occupying, result)
    }

    @Test
    fun deletedAndRecreatedSundayServiceGetsCanonicalIdAgain() {
        val date = LocalDate.of(2026, 12, 6).toEpochDay()
        val loc = SyncIds.mainChurchUuid
        val first = SyncIds.uuidForSundayGathering(null, null, null, loc, date, false)
        // After deletion the caller reports the slot free; recreating yields
        // the same canonical ID, so sync converges on one gathering.
        val recreated = SyncIds.uuidForSundayGathering(null, null, null, loc, date, false)
        assertEquals(first, recreated)
    }

    // --------------------------------------------------------- Version vectors

    private fun meta(
        deviceA: Long = 0,
        deviceB: Long = 0,
        updatedAt: Long = 1_000L,
        device: String = "dev-a",
        deletedAt: Long? = null
    ) = VersionedMeta(
        versionVector = buildMap {
            if (deviceA > 0) put("dev-a", deviceA)
            if (deviceB > 0) put("dev-b", deviceB)
        },
        updatedAt = updatedAt,
        updatedByDevice = device,
        deletedAt = deletedAt
    )

    @Test
    fun vectorEncodeDecodeRoundTripIsStable() {
        val vector = mapOf("dev-b" to 2L, "dev-a" to 5L)
        val encoded = VersionVector.encode(vector)
        assertEquals("dev-a:5;dev-b:2", encoded)
        assertEquals(vector, VersionVector.decode(encoded))
        assertEquals(emptyMap<String, Long>(), VersionVector.decode(""))
        assertEquals(emptyMap<String, Long>(), VersionVector.decode(null))
    }

    @Test
    fun dominatingVectorWinsCausally() {
        val now = 10_000L
        val local = meta(deviceA = 1, updatedAt = 1_000L)
        val incoming = meta(deviceA = 2, updatedAt = 2_000L, device = "dev-b")
        val resolution = VersionMerge.decide(local, incoming, identicalContent = false, nowMillis = now)
        assertTrue(resolution.chooseIncoming)
        assertFalse(resolution.isConflict)
        assertEquals(incoming.versionVector, resolution.joinedVersionVector)
    }

    @Test
    fun busyPhoneCounterDoesNotSilentlyOverwriteConcurrentEdit() {
        // dev-b has a huge counter but did not descend from dev-a's edit:
        // neither vector dominates, so this is a detected conflict.
        val now = 10_000L
        val local = meta(deviceA = 1, updatedAt = 5_000L)
        val incoming = meta(deviceB = 99, updatedAt = 4_000L, device = "dev-b")
        val resolution = VersionMerge.decide(local, incoming, identicalContent = false, nowMillis = now)
        assertTrue(resolution.isConflict)
        // Both timestamps trusted, local is newer -> local content kept,
        // vectors joined so the next edit dominates both.
        assertFalse(resolution.chooseIncoming)
        assertEquals(mapOf("dev-a" to 1L, "dev-b" to 99L), resolution.joinedVersionVector)
    }

    @Test
    fun identicalConcurrentContentJoinsSilently() {
        val now = 10_000L
        val local = meta(deviceA = 1, updatedAt = 1_000L)
        val incoming = meta(deviceB = 3, updatedAt = 2_000L, device = "dev-b")
        val resolution = VersionMerge.decide(local, incoming, identicalContent = true, nowMillis = now)
        assertFalse(resolution.isConflict)
        assertEquals(mapOf("dev-a" to 1L, "dev-b" to 3L), resolution.joinedVersionVector)
    }

    @Test
    fun futureTimestampBeyondToleranceIsDistrusted() {
        val now = 10_000L
        val local = meta(deviceA = 1, updatedAt = 9_000L)
        val incoming = meta(deviceB = 1, updatedAt = now + 60 * 60 * 1000L, device = "dev-b")
        val resolution = VersionMerge.decide(local, incoming, identicalContent = false, nowMillis = now)
        assertTrue(resolution.isConflict)
        assertFalse(resolution.chooseIncoming)
    }

    @Test
    fun weekLateImportOfOldTimestampIsStillTrusted() {
        // Exported a week before import: the record timestamp is old, which
        // is normal and must not be treated as clock skew.
        val exportedAt = 1_000_000L
        val importNow = exportedAt + 7L * 24 * 60 * 60 * 1000L
        val local = meta(deviceA = 1, updatedAt = exportedAt - 1_000L)
        val incoming = meta(deviceB = 1, updatedAt = exportedAt, device = "dev-b")
        val resolution = VersionMerge.decide(
            local, incoming, identicalContent = false, nowMillis = importNow
        )
        assertTrue(resolution.isConflict)
        assertTrue(resolution.chooseIncoming) // newer trusted timestamp wins
    }

    @Test
    fun equalVectorsWithDifferentContentResolveDeterministically() {
        val now = 10_000L
        val local = meta(deviceA = 1, updatedAt = 5_000L, device = "dev-a")
        val incoming = meta(deviceA = 1, updatedAt = 5_000L, device = "dev-b")
        val first = VersionMerge.decide(local, incoming, identicalContent = false, nowMillis = now)
        val second = VersionMerge.decide(local, incoming, identicalContent = false, nowMillis = now)
        assertEquals(first.chooseIncoming, second.chooseIncoming)
        assertTrue(first.isConflict)
    }

    @Test
    fun equalTimeDeleteWinsOverEdit() {
        val now = 10_000L
        val local = meta(deviceA = 1, updatedAt = 5_000L, deletedAt = null)
        val incoming = meta(deviceB = 1, updatedAt = 5_000L, device = "dev-b", deletedAt = 5_000L)
        val resolution = VersionMerge.decide(local, incoming, identicalContent = false, nowMillis = now)
        assertTrue(resolution.chooseIncoming)
        assertTrue(resolution.isConflict)
    }

    @Test
    fun importingSameVersionTwiceIsNoOp() {
        val now = 10_000L
        val record = meta(deviceA = 2, updatedAt = 5_000L)
        val resolution = VersionMerge.decide(record, record, identicalContent = true, nowMillis = now)
        assertFalse(resolution.isConflict)
        assertFalse(resolution.chooseIncoming)
    }

    // ------------------------------------------------------------- QR/profile

    private fun person(
        uuid: String = "person-1",
        profile: Profile = Profile.YA,
        secondary: Profile? = null,
        birthdate: LocalDate? = null,
        manualAge: Int? = null,
        gender: Gender? = null
    ) = Person(
        uuid = uuid,
        name = "Test Person",
        phone = "",
        birthdateEpochDay = birthdate?.toEpochDay(),
        manualAge = manualAge,
        gender = gender?.name,
        profile = profile.code,
        secondaryProfile = secondary?.code,
        status = PersonStatus.MEMBER.name,
        homeLocationUuid = SyncIds.mainChurchUuid
    )

    @Test
    fun existingQrTokenIsPreservedExactlyByNormalization() {
        val p = person()
        val existing = mapOf(p.uuid to listOf(PersonQrToken(token = tokenA, personUuid = p.uuid, isPrimary = true)))
        val (_, tokens) = ProfileRules.normalizeCollectionWithTokens(
            people = listOf(p), today = today, existingTokens = existing
        ) { "X".repeat(22) }
        assertEquals(tokenA, tokens.single().token)
    }

    @Test
    fun missingQrTokenGetsFreshValidToken() {
        val p = person()
        val (_, tokens) = ProfileRules.normalizeCollectionWithTokens(
            people = listOf(p), today = today, existingTokens = emptyMap()
        ) { tokenA }
        assertEquals(tokenA, tokens.single().token)
        assertTrue(QrTokens.isValid(tokens.single().token))
    }

    @Test
    fun guestStatusKeepsGuestMarkerWithoutAgeBandDerivation() {
        val guest = person(profile = Profile.FT).copy(status = PersonStatus.GUEST.name)
        val normalized = ProfileRules.normalize(guest, today)
        assertEquals(Profile.FT, normalized.profileEnum)
        assertNull(normalized.secondaryProfileEnum)
        assertEquals(PersonStatus.GUEST, normalized.statusEnum)
    }

    @Test
    fun gatheringFactoryUsesCanonicalSundayId() {
        val date = LocalDate.of(2026, 12, 6).toEpochDay()
        val gathering = Gathering.mainSundayService(date, now = 42L)
        assertEquals(SyncIds.sundayGatheringUuid(SyncIds.mainChurchUuid, date), gathering.uuid)
        assertEquals(SyncIds.sundayServiceTypeUuid, gathering.typeUuid)
        assertEquals(SyncIds.mainChurchUuid, gathering.locationUuid)
    }

    @Test
    fun attendanceRoleDefaultsToAttendeeAndServingIsDistinct() {
        val attendee = ph.jiln.attendance.data.AttendanceRecord(
            uuid = SyncIds.attendanceUuid("p1", "g1"), personUuid = "p1", gatheringUuid = "g1"
        )
        assertEquals(AttendanceRole.ATTENDEE, attendee.roleEnum)
        assertFalse(attendee.isServing)
        val serving = attendee.copy(role = AttendanceRole.SERVING.name)
        assertTrue(serving.isServing)
    }

    @Test
    fun legacyAttendanceCarriesPersonUuidAndDate() {
        val legacy = LegacyAttendance(personUuid = "person-1", dateEpochDay = 20_000L)
        assertEquals("person-1", legacy.personUuid)
        assertEquals(20_000L, legacy.dateEpochDay)
    }
}
