package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.AttendanceRole
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.ui.parseGatheringTime

class Phase2GatheringsTest {

    @Test
    fun parseGatheringTimeHandlesAmPmAnd24Hour() {
        assertEquals(14 * 60, parseGatheringTime("2 PM"))
        assertEquals(14 * 60 + 30, parseGatheringTime("2:30 PM"))
        assertEquals(9 * 60, parseGatheringTime("9 AM"))
        assertEquals(0, parseGatheringTime("12 AM"))
        assertEquals(12 * 60, parseGatheringTime("12 PM"))
        assertEquals(14 * 60, parseGatheringTime("14:00"))
        assertEquals(14 * 60, parseGatheringTime("14"))
        assertEquals(null, parseGatheringTime(""))
        assertEquals(null, parseGatheringTime("25:00"))
        assertEquals(null, parseGatheringTime("noon"))
    }

    @Test
    fun samePersonCanAttendMorningAndServeAfternoonWithDifferentGatheringIds() {
        val date = 20_700L
        val morning = SyncIds.sundayGatheringUuid(SyncIds.mainChurchUuid, date)
        val afternoon = SyncIds.uuidForSundayGathering(
            null, null, null, SyncIds.topasSogodUuid, date, canonicalOccupiedByOther = false
        )
        assertNotEquals(morning, afternoon)
        val morningRecord = AttendanceRecord(
            uuid = SyncIds.attendanceUuid("person-1", morning),
            personUuid = "person-1", gatheringUuid = morning, role = AttendanceRole.ATTENDEE.name
        )
        val afternoonRecord = AttendanceRecord(
            uuid = SyncIds.attendanceUuid("person-1", afternoon),
            personUuid = "person-1", gatheringUuid = afternoon, role = AttendanceRole.SERVING.name
        )
        assertNotEquals(morningRecord.uuid, afternoonRecord.uuid)
        assertFalse(morningRecord.isServing)
        assertTrue(afternoonRecord.isServing)
        // Serving is excluded from a default attendee headcount by role.
        val records = listOf(morningRecord, afternoonRecord)
        assertEquals(0, records.count { it.gatheringUuid == afternoon && !it.isServing })
        assertEquals(1, records.count { it.isServing })
    }

    @Test
    fun canonicalSundayIdsDifferByLocationSoExtensionsDoNotCollide() {
        val date = 20_700L
        val ids = listOf(
            SyncIds.mainChurchUuid,
            SyncIds.topasSogodUuid,
            SyncIds.stoDomingoUuid,
            SyncIds.dolorosaUuid
        ).map { SyncIds.sundayGatheringUuid(it, date) }
        assertEquals(4, ids.toSet().size)
    }

    @Test
    fun additionalSundayServiceGetsRandomIdNotCanonical() {
        val date = 20_700L
        val canonical = SyncIds.sundayGatheringUuid(SyncIds.mainChurchUuid, date)
        val extra = SyncIds.uuidForSundayGathering(
            null, null, null, SyncIds.mainChurchUuid, date, canonicalOccupiedByOther = true
        ) { "extra-random" }
        assertEquals("extra-random", extra)
        assertNotEquals(canonical, extra)
    }
}
