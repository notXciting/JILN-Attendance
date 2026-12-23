package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Test
import ph.jiln.attendance.data.QrCheckIn
import ph.jiln.attendance.data.QrScanStatus

/** Door-scan decision logic (the camera itself is not testable here). */
class QrCheckInTest {

    private fun decide(
        tokenFound: Boolean = true,
        personFound: Boolean = true,
        personInactive: Boolean = false,
        alreadyMarkedActive: Boolean = false
    ) = QrCheckIn.decide(tokenFound, personFound, personInactive, alreadyMarkedActive)

    @Test
    fun unknownTokenIsNotRecognized() {
        assertEquals(QrScanStatus.UNKNOWN, decide(tokenFound = false))
    }

    @Test
    fun tokenWithoutPersonIsNotRecognized() {
        assertEquals(QrScanStatus.UNKNOWN, decide(personFound = false))
    }

    @Test
    fun archivedOrDeletedPersonIsInactive() {
        assertEquals(QrScanStatus.INACTIVE, decide(personInactive = true))
        // Inactive wins even when a mark already exists.
        assertEquals(QrScanStatus.INACTIVE, decide(personInactive = true, alreadyMarkedActive = true))
    }

    @Test
    fun alreadyMarkedIsReportedWithoutChanges() {
        assertEquals(QrScanStatus.ALREADY_PRESENT, decide(alreadyMarkedActive = true))
    }

    @Test
    fun cleanScanMarksPresent() {
        assertEquals(QrScanStatus.PRESENT, decide())
    }
}
