package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test
import ph.jiln.attendance.data.Gathering
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.ui.AttendancePreset
import ph.jiln.attendance.ui.AttendanceSelection
import ph.jiln.attendance.ui.AttendanceTarget
import java.time.LocalDate
import java.time.YearMonth

class AttendancePresetTest {

    private val sunday = LocalDate.of(2026, 12, 27)

    @Test
    fun homeTargetKeepsLocationAndDateEvenWhenTheGatheringDoesNotExistYet() {
        // AttendanceTarget carries everything needed; no gathering list is consulted.
        val target = AttendanceTarget(
            gatheringUuid = SyncIds.sundayGatheringUuid(SyncIds.topasSogodUuid, sunday.toEpochDay()),
            locationUuid = SyncIds.topasSogodUuid,
            sunday = sunday
        )
        val selection = AttendancePreset.selectionFor(target)
        assertEquals(SyncIds.topasSogodUuid, selection.locationUuid)
        assertEquals(YearMonth.of(2026, 12), selection.month)
        assertEquals(sunday, selection.sunday)
        assertEquals(target.gatheringUuid, selection.gatheringUuid)
    }

    @Test
    fun presetReplacesAPreviousSelectionShowingAnotherLocation() {
        val previous = AttendanceSelection(
            locationUuid = SyncIds.mainChurchUuid,
            month = YearMonth.of(2026, 11),
            sunday = LocalDate.of(2026, 11, 29),
            gatheringUuid = "old-gathering"
        )
        val target = AttendanceTarget(
            gatheringUuid = "topas-gathering",
            locationUuid = SyncIds.topasSogodUuid,
            sunday = sunday
        )
        val selection = AttendancePreset.selectionFor(target)
        assertNotEquals(previous.locationUuid, selection.locationUuid)
        assertEquals(SyncIds.topasSogodUuid, selection.locationUuid)
        assertEquals(sunday, selection.sunday)
        assertEquals("topas-gathering", selection.gatheringUuid)
    }

    @Test
    fun gatheringCardUsesThatGatheringsLocationAndDate() {
        val gathering = Gathering(
            uuid = "g-topas-1220",
            typeUuid = SyncIds.sundayServiceTypeUuid,
            locationUuid = SyncIds.topasSogodUuid,
            dateEpochDay = LocalDate.of(2026, 12, 20).toEpochDay(),
            title = "Sunday Service"
        )
        val selection = AttendancePreset.selectionFor(gathering)
        assertEquals("g-topas-1220", selection.gatheringUuid)
        assertEquals(SyncIds.topasSogodUuid, selection.locationUuid)
        assertEquals(YearMonth.of(2026, 12), selection.month)
        assertEquals(LocalDate.of(2026, 12, 20), selection.sunday)
    }

    @Test
    fun monthBoundarySundayResolvesToItsOwnMonth() {
        val target = AttendanceTarget(
            gatheringUuid = "g",
            locationUuid = SyncIds.mainChurchUuid,
            sunday = LocalDate.of(2026, 11, 29)
        )
        assertEquals(YearMonth.of(2026, 11), AttendancePreset.selectionFor(target).month)
    }
}
