package ph.jiln.attendance.ui

import ph.jiln.attendance.data.Person

/** Pure selection rules for bulk attendance actions. */
object AttendanceBulk {

    /**
     * People "Mark all present" may mark: active members only. Guests are
     * visitors, not part of the member headcount, and archived people are
     * never marked in bulk.
     */
    fun memberIdsForMarkAll(people: List<Person>): List<String> =
        people.filter { !it.isGuest && !it.isArchived }.map { it.uuid }
}
