package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import ph.jiln.attendance.data.AppSettings
import ph.jiln.attendance.data.Location
import ph.jiln.attendance.data.SyncIds
import ph.jiln.attendance.ui.LocationDefaults

/** A phone picks Main Church by default; a manual pick always wins. */
class LocationDefaultsTest {

    private val main = Location(uuid = SyncIds.mainChurchUuid, name = "Main Church", isMainChurch = true, sortOrder = 0)
    private val topas = Location(uuid = SyncIds.topasSogodUuid, name = "Topas Sogod", sortOrder = 1)
    private val locations = listOf(main, topas)

    private val settings = AppSettings()

    @Test
    fun defaultsToMainChurch() {
        assertEquals(
            SyncIds.mainChurchUuid,
            LocationDefaults.defaultLocationUuid(locations, settings)
        )
    }

    @Test
    fun firstLocationWhenNoneIsMarkedMainChurch() {
        assertEquals(
            SyncIds.topasSogodUuid,
            LocationDefaults.defaultLocationUuid(listOf(topas), settings)
        )
    }

    @Test
    fun noDefaultBeforeSettingsLoad() {
        // The screen must wait instead of settling on Main Church first.
        assertNull(LocationDefaults.defaultLocationUuid(locations, null))
        assertNull(LocationDefaults.defaultLocationUuid(emptyList(), settings))
    }

    @Test
    fun manualPickIsKeptOverTheDefault() {
        assertEquals(
            SyncIds.topasSogodUuid,
            LocationDefaults.resolveSelection(
                selectedUuid = SyncIds.topasSogodUuid,
                locations = locations,
                settings = settings
            )
        )
        // Nothing picked yet: the default fills in.
        assertEquals(
            SyncIds.mainChurchUuid,
            LocationDefaults.resolveSelection(null, locations, settings)
        )
    }
}
