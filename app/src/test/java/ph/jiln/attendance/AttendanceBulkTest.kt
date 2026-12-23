package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Test
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonStatus
import ph.jiln.attendance.ui.AttendanceBulk

/** R8: "Mark all present" never marks guests or archived people. */
class AttendanceBulkTest {

    private fun person(uuid: String, guest: Boolean = false, archived: Boolean = false) = Person(
        uuid = uuid,
        name = uuid,
        status = if (guest) PersonStatus.GUEST.name else PersonStatus.MEMBER.name,
        isArchived = archived
    )

    @Test
    fun markAllSkipsGuestsAndArchivedPeople() {
        val people = listOf(
            person("member-1"),
            person("member-2"),
            person("guest-1", guest = true),
            person("archived-1", archived = true)
        )
        assertEquals(listOf("member-1", "member-2"), AttendanceBulk.memberIdsForMarkAll(people))
    }

    @Test
    fun markAllWithOnlyGuestsSelectsNobody() {
        assertEquals(
            emptyList<String>(),
            AttendanceBulk.memberIdsForMarkAll(listOf(person("guest-1", guest = true)))
        )
    }
}
