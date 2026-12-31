package ph.jiln.attendance.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * Attendance 2.0 pure helpers: the "Review & finish service" summary and the
 * session undo snapshot. No Android types here so unit tests run on the JVM.
 */
data class AttendanceSessionSummary(
    val presentMembers: Int,
    val excusedMembers: Int,
    val absentMembers: Int,
    val presentGuests: Int,
    val firstTimersPresent: Int,
    val visitorsPresent: Int,
    val walkInCount: Int
) {
    /** People known by name (members + guests), not counting anonymous walk-ins. */
    val namedPresent: Int get() = presentMembers + presentGuests

    /** Named present plus the anonymous headcount at the door. */
    val totalPresent: Int get() = namedPresent + walkInCount
}

object AttendanceSession {

    /**
     * Summarizes one gathering from the active (non-archived, non-deleted)
     * people and the active attendance rows. Members are active non-guests;
     * excused members are neither present nor absent, so they are not counted
     * in the absent tally.
     */
    fun summarize(
        people: List<Person>,
        records: List<AttendanceRecord>,
        gatheringUuid: String,
        walkInCount: Int = 0
    ): AttendanceSessionSummary {
        val active = people.filter { it.deletedAt == null && !it.isArchived }
        val byUuid = active.associateBy { it.uuid }
        val marks = records.filter {
            it.gatheringUuid == gatheringUuid && it.deletedAt == null && byUuid.containsKey(it.personUuid)
        }
        val present = marks.filter { it.statusEnum == AttendanceStatus.PRESENT }.map { byUuid.getValue(it.personUuid) }
        val excused = marks.filter { it.statusEnum == AttendanceStatus.EXCUSED }.map { byUuid.getValue(it.personUuid) }
        val members = active.filter { !it.isGuest }
        val memberIds = members.map { it.uuid }.toSet()
        val presentMembers = present.count { it.uuid in memberIds }
        val excusedMembers = excused.count { it.uuid in memberIds }
        val presentGuests = present.filter { it.isGuest }
        return AttendanceSessionSummary(
            presentMembers = presentMembers,
            excusedMembers = excusedMembers,
            absentMembers = (members.size - presentMembers - excusedMembers).coerceAtLeast(0),
            presentGuests = presentGuests.size,
            firstTimersPresent = presentGuests.count { it.hasProfile(Profile.FT) },
            visitorsPresent = presentGuests.count { it.hasProfile(Profile.VISIT) && !it.hasProfile(Profile.FT) },
            walkInCount = walkInCount.coerceAtLeast(0)
        )
    }

    /** "10:42 AM" for a checked-in timestamp, or null when it wasn't recorded. */
    fun formatCheckedInTime(epochMillis: Long?, zone: ZoneId = ZoneId.systemDefault()): String? {
        if (epochMillis == null || epochMillis <= 0L) return null
        val time = Instant.ofEpochMilli(epochMillis).atZone(zone).toLocalTime()
        return time.format(DateTimeFormatter.ofPattern("h:mm a", Locale.US))
    }

    /** The message shown after an action; [status] null means "not marked". */
    fun actionLabel(status: AttendanceStatus?): String = when (status) {
        null -> "Not marked"
        AttendanceStatus.PRESENT -> "Present"
        AttendanceStatus.EXCUSED -> "Excused"
    }

    /** Short confirmation for a bulk action over [count] people. */
    fun bulkConfirmation(count: Int, status: AttendanceStatus?): String = when (status) {
        null -> "$count unmarked"
        AttendanceStatus.PRESENT -> "$count marked present"
        AttendanceStatus.EXCUSED -> "$count marked excused"
    }

    /** Past-tense label for the session undo message over [count] people. */
    fun undoLabel(count: Int, status: AttendanceStatus?): String = when (status) {
        null -> if (count == 1) "unmarked" else "$count unmarked"
        AttendanceStatus.PRESENT -> if (count == 1) "marked present" else "$count marked present"
        AttendanceStatus.EXCUSED -> if (count == 1) "marked excused" else "$count marked excused"
    }
}

/**
 * One row's state before an attendance action, kept so the session undo can
 * put it back: [before] null means the row did not exist yet.
 */
data class AttendanceSnapshot(
    val personUuid: String,
    val gatheringUuid: String,
    val before: AttendanceRecord?
)
