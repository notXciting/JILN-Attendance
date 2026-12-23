package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.PersonConflictDiff
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.data.SyncMerger
import ph.jiln.attendance.data.SyncPayload
import ph.jiln.attendance.data.VersionVector

/** R4 detail view: each conflicting person is named with keep/lose per field. */
class SyncConflictDetailsTest {

    private fun person(
        name: String = "Ana Reyes",
        phone: String = "",
        notes: String = "",
        home: String? = SyncIds.mainChurchUuid,
        deleted: Long? = null
    ) = Person(
        uuid = "p-1", name = name, phone = phone, notes = notes,
        homeLocationUuid = home, createdAt = 0L, updatedAt = 0L, deletedAt = deleted
    )

    private fun versioned(
        p: Person,
        device: String,
        counter: Long,
        updated: Long
    ) = p.copy(
        versionVector = VersionVector.encode(mapOf(device to counter)),
        updatedByDevice = device,
        updatedAt = updated
    )

    @Test
    fun incomingWinnerShowsIncomingValuesKeptAndLocalValuesLost() {
        val conflict = PersonConflictDiff.between(
            local = person(phone = "09171112222", notes = ""),
            incoming = person(phone = "", notes = "Edited on team B"),
            keepIncoming = true
        )!!
        val phone = conflict.fields.first { it.field == "Phone" }
        assertEquals("None", phone.kept)
        assertEquals("09171112222", phone.lost)
        val notes = conflict.fields.first { it.field == "Notes" }
        assertEquals("Edited on team B", notes.kept)
        assertEquals("None", notes.lost)
        // Unchanged fields are not listed.
        assertTrue(conflict.fields.none { it.field == "Home location" })
    }

    @Test
    fun localWinnerReversesKeptAndLost() {
        val conflict = PersonConflictDiff.between(
            local = person(name = "Ana Reyes", phone = "111"),
            incoming = person(name = "Ana R.", phone = "222"),
            keepIncoming = false
        )!!
        assertFalse(conflict.keptIncoming)
        assertEquals("Ana Reyes", conflict.personName)
        val name = conflict.fields.first { it.field == "Name" }
        assertEquals("Ana Reyes", name.kept)
        assertEquals("Ana R.", name.lost)
        val phone = conflict.fields.first { it.field == "Phone" }
        assertEquals("111", phone.kept)
        assertEquals("222", phone.lost)
    }

    @Test
    fun homeLocationIsShownByNameAndDeletionAsYesNo() {
        val conflict = PersonConflictDiff.between(
            local = person(home = SyncIds.mainChurchUuid),
            incoming = person(home = SyncIds.topasSogodUuid, deleted = 500L),
            keepIncoming = true
        ) { uuid ->
            if (uuid == SyncIds.topasSogodUuid) "Topas Sogod" else "Main Church"
        }!!
        val home = conflict.fields.first { it.field == "Home location" }
        assertEquals("Topas Sogod", home.kept)
        assertEquals("Main Church", home.lost)
        val deleted = conflict.fields.first { it.field == "Deleted" }
        assertEquals("Yes", deleted.kept)
        assertEquals("No", deleted.lost)
    }

    @Test
    fun identicalRecordsHaveNoConflictDetail() {
        assertNull(PersonConflictDiff.between(person(), person(), keepIncoming = true))
    }

    @Test
    fun mergeSummaryDescribesEachConflictingPersonWithKeepAndLose() {
        val local = versioned(person(phone = "111"), "dev-a", 1L, 100L)
        val incoming = versioned(person(phone = "222", notes = "team note"), "dev-b", 1L, 200L)
        val outcome = SyncMerger.merge(
            local = SyncPayload(people = listOf(local)),
            incoming = SyncPayload(people = listOf(incoming)),
            nowMillis = 1_000L,
            currentRole = "MAIN",
            localAssignedLocationUuid = null,
            localEpoch = "epoch-1",
            localBaselineLoaded = true
        )
        val text = outcome.summary.describe()
        assertTrue(text, text.contains("Person conflicts (1)"))
        assertTrue(text, text.contains("Ana Reyes"))
        assertTrue(text, text.contains("Phone: keep \"222\" · lose \"111\""))
        assertTrue(text, text.contains("Notes: keep \"team note\" · lose \"None\""))
        // The person detail replaces the old one-line generic entry.
        assertTrue(outcome.summary.conflicts.isEmpty())
    }
}
