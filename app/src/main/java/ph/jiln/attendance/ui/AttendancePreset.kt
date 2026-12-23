package ph.jiln.attendance.ui

import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.Gathering
import java.time.LocalDate
import java.time.YearMonth

/** Where "open attendance" should land: a gathering plus the screen context around it. */
data class AttendanceTarget(
    val gatheringUuid: String,
    val locationUuid: String,
    val sunday: LocalDate
)

/**
 * Pure resolution of an attendance deep link into the selection the
 * Attendance screen shows. Deliberately independent of the loaded
 * gatherings/locations lists: the target's location and date are known
 * from the caller, so the preset is correct even before the database
 * flows have emitted (and even when that Sunday's gathering row does not
 * exist yet — the screen creates it).
 *
 * The result *replaces* the previous selection, so opening attendance from
 * Home or the Gatherings list always wins over whatever the Attendance tab
 * was last showing.
 */
object AttendancePreset {

    fun selectionFor(target: AttendanceTarget): AttendanceSelection =
        AttendanceSelection(
            locationUuid = target.locationUuid,
            month = YearMonth.from(target.sunday),
            sunday = target.sunday,
            gatheringUuid = target.gatheringUuid
        )

    /** Deep link from a Gatherings list card: use the gathering's own location and date. */
    fun selectionFor(gathering: Gathering): AttendanceSelection =
        AttendanceSelection(
            locationUuid = gathering.locationUuid,
            month = YearMonth.from(DateUtils.fromEpochDay(gathering.dateEpochDay)),
            sunday = DateUtils.fromEpochDay(gathering.dateEpochDay),
            gatheringUuid = gathering.uuid
        )
}
