package ph.jiln.attendance

import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.assertEquals
import org.junit.Test
import ph.jiln.attendance.data.SetupRules

/** Setup and restore rules for a one-location-per-phone app. */
class SetupRulesTest {

    @Test
    fun blankLocationNameIsRejected() {
        assertEquals("Type a location name first.", SetupRules.locationNameError("   "))
    }

    @Test
    fun tooShortLocationNameIsRejected() {
        val error = SetupRules.locationNameError("A")
        assertTrue(error!!.contains("2 characters"))
    }

    @Test
    fun validLocationNamePasses() {
        assertNull(SetupRules.locationNameError("Topas Sogod"))
        assertNull(SetupRules.locationNameError("  Main Church  "))
    }

    @Test
    fun singleLocationBackupIsAccepted() {
        assertNull(SetupRules.backupLocationError(listOf("Main Church")))
        assertNull(SetupRules.backupLocationError(emptyList()))
    }

    @Test
    fun multiLocationBackupIsRejectedWithAnExplanation() {
        val error = SetupRules.backupLocationError(listOf("Main Church", "Topas Sogod"))!!
        assertTrue(error, error.contains("2 locations"))
        assertTrue(error, error.contains("Main Church, Topas Sogod"))
        assertTrue(error, error.contains("one location per phone"))
        assertTrue(error, error.contains("cannot be restored"))
    }
}
