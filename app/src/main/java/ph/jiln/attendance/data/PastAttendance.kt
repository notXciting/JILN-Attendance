package ph.jiln.attendance.data

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

/**
 * 5.0 past-attendance rules.
 *
 * Past means a gathering dated before today; today's gathering stays editable
 * and locks by itself once its day has passed.
 *
 * Members who were deleted (Trash) or archived keep their place on past
 * rosters so history stays complete:
 * - Removed (trashed) members are listed on a past gathering when they have
 *   an attendance record for it, badged "Removed" and view-only.
 * - Archived members are listed on past gatherings only, badged "Archived"
 *   and view-only.
 * - Today's and future rosters are exactly as before.
 *
 * Pure JVM (no Android types) so every rule is unit-tested.
 */
object PastAttendance {

    /** True when the gathering's date is before [today]. */
    fun isPast(gatheringEpochDay: Long?, today: LocalDate): Boolean =
        gatheringEpochDay != null && gatheringEpochDay < today.toEpochDay()

    /**
     * The read-only lock applies only when the setting is on and the gathering
     * is past, unless a temporary scoped unlock covers this gathering.
     */
    fun isLocked(
        lockEnabled: Boolean,
        gatheringEpochDay: Long?,
        today: LocalDate,
        unlocks: List<ScopedUnlock> = emptyList()
    ): Boolean = lockEnabled && isPast(gatheringEpochDay, today) &&
        unlocks.none { it.covers(gatheringEpochDay) }

    /** How much past attendance one Unlock-sheet choice makes editable. */
    enum class UnlockScope {
        /** Only the selected gathering. */
        GATHERING,
        /** Every gathering in the same Monday–Sunday week. */
        WEEK,
        /** Every gathering in the same calendar month. */
        MONTH,
        /** Every past gathering. */
        ALL
    }

    /**
     * A temporary unlock granted from the Attendance Unlock sheet. It lives in
     * memory only: leaving the Attendance screen or closing the app re-locks.
     */
    data class ScopedUnlock(val scope: UnlockScope, val anchorEpochDay: Long) {
        fun covers(gatheringEpochDay: Long?): Boolean {
            if (gatheringEpochDay == null) return false
            return when (scope) {
                UnlockScope.GATHERING -> gatheringEpochDay == anchorEpochDay
                UnlockScope.WEEK -> weekStartEpochDay(gatheringEpochDay) == weekStartEpochDay(anchorEpochDay)
                UnlockScope.MONTH -> monthKey(gatheringEpochDay) == monthKey(anchorEpochDay)
                UnlockScope.ALL -> true
            }
        }
    }

    /**
     * The Monday of the gathering's week as an epoch day, matching the Overall
     * report's "Week of …" buckets (Monday–Sunday weeks).
     */
    fun weekStartEpochDay(epochDay: Long): Long {
        val mondayBased = LocalDate.ofEpochDay(epochDay).dayOfWeek.value // Mon=1 .. Sun=7
        return epochDay - (mondayBased - 1)
    }

    private fun monthKey(epochDay: Long): String {
        val date = LocalDate.ofEpochDay(epochDay)
        return "${date.year}-${date.monthValue}"
    }

    /** How one roster row behaves on the Attendance screen. */
    enum class Access {
        /** Can be marked present / absent / not marked. */
        EDITABLE,

        /** An ordinary member on a locked past gathering: view-only. */
        LOCKED,

        /** Archived member on a past gathering: view-only, badged "Archived". */
        ARCHIVED,

        /** Trashed member on a past gathering: view-only, badged "Removed". */
        REMOVED
    }

    data class Entry(val person: Person, val access: Access) {
        val editable: Boolean get() = access == Access.EDITABLE
        val removed: Boolean get() = access == Access.REMOVED
        val archived: Boolean get() = access == Access.ARCHIVED
        val viewOnly: Boolean get() = access != Access.EDITABLE

        /** Small muted pill beside the name, or null for none. */
        val badge: String?
            get() = when (access) {
                Access.REMOVED -> "Removed"
                Access.ARCHIVED -> "Archived"
                else -> null
            }
    }

    /**
     * Roster rows for one gathering.
     *
     * @param people every person not in the Trash (archived included).
     * @param trashed people in the Trash (restorable, not merged).
     * @param markedPersonUuids people with an active attendance row in this gathering,
     *   present or absent (a removed member with no record there has no history to show).
     */
    fun roster(
        people: List<Person>,
        trashed: List<Person>,
        markedPersonUuids: Set<String>,
        past: Boolean,
        locked: Boolean
    ): List<Entry> {
        val entries = mutableListOf<Entry>()
        for (person in people) {
            if (person.mergedIntoUuid != null) continue
            if (person.isArchived && !past) continue
            val access = when {
                person.isArchived -> Access.ARCHIVED
                locked -> Access.LOCKED
                else -> Access.EDITABLE
            }
            entries += Entry(person, access)
        }
        if (past) {
            for (person in trashed) {
                if (person.deletedAt == null || person.mergedIntoUuid != null) continue
                if (person.uuid !in markedPersonUuids) continue
                entries += Entry(person, Access.REMOVED)
            }
        }
        return entries.sortedWith(
            compareBy<Entry> { it.person.profileEnum.ordinal }.thenBy { it.person.name.lowercase() }
        )
    }

    /** "12 Jan 2027" for when a member was removed (Trash date), or null. */
    fun removedDateLabel(deletedAt: Long?, zone: ZoneId = ZoneId.systemDefault()): String? =
        deletedAt?.let { millis ->
            runCatching {
                DateUtils.formatDisplay(Instant.ofEpochMilli(millis).atZone(zone).toLocalDate())
            }.getOrNull()
        }
}
