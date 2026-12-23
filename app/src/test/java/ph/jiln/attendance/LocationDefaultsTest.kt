package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ph.jiln.attendance.data.AppSettings
import ph.jiln.attendance.data.Location
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.ui.LocationDefaults

/** R7: a Team phone starts on its assigned location; a manual pick always wins. */
class LocationDefaultsTest {

    private val main = Location(uuid = SyncIds.mainChurchUuid, name = "Main Church", isMainChurch = true, sortOrder = 0)
    private val topas = Location(uuid = SyncIds.topasSogodUuid, name = "Topas Sogod", sortOrder = 1)
    private val locations = listOf(main, topas)

    private fun settings(role: String?, assigned: String?) = AppSettings(
        deviceRole = role,
        assignedLocationUuid = assigned
    )

    @Test
    fun teamPhoneDefaultsToItsAssignedLocation() {
        assertEquals(
            SyncIds.topasSogodUuid,
            LocationDefaults.defaultLocationUuid(locations, settings("TEAM", SyncIds.topasSogodUuid))
        )
    }

    @Test
    fun mainPhoneDefaultsToMainChurchEvenWithAnAssignedLocation() {
        assertEquals(
            SyncIds.mainChurchUuid,
            LocationDefaults.defaultLocationUuid(locations, settings("MAIN", SyncIds.topasSogodUuid))
        )
    }

    @Test
    fun teamPhoneWithAMissingAssignedLocationFallsBackToMainChurch() {
        assertEquals(
            SyncIds.mainChurchUuid,
            LocationDefaults.defaultLocationUuid(locations, settings("TEAM", "deleted-location"))
        )
    }

    @Test
    fun noDefaultBeforeSettingsLoad() {
        // The screen must wait instead of settling on Main Church first.
        assertNull(LocationDefaults.defaultLocationUuid(locations, null))
        assertNull(LocationDefaults.defaultLocationUuid(emptyList(), settings("TEAM", SyncIds.topasSogodUuid)))
    }

    @Test
    fun manualPickIsKeptOverTheDefault() {
        assertEquals(
            SyncIds.mainChurchUuid,
            LocationDefaults.resolveSelection(
                selectedUuid = SyncIds.mainChurchUuid,
                locations = locations,
                settings = settings("TEAM", SyncIds.topasSogodUuid)
            )
        )
        // Nothing picked yet: the assigned default fills in.
        assertEquals(
            SyncIds.topasSogodUuid,
            LocationDefaults.resolveSelection(null, locations, settings("TEAM", SyncIds.topasSogodUuid))
        )
    }
}
