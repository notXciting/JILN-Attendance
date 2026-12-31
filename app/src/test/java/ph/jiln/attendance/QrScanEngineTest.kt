package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ph.jiln.attendance.data.DecodedQr
import ph.jiln.attendance.data.DoorLog
import ph.jiln.attendance.data.QrCheckIn
import ph.jiln.attendance.data.QrScanEngine
import ph.jiln.attendance.data.QrScanStatus
import ph.jiln.attendance.data.QrTokens
import ph.jiln.attendance.data.ScanGate
import java.time.Instant
import java.time.ZoneId

/**
 * Scanner 2.0 pure rules: payload classification, debounce, the door session
 * log, undo eligibility, card expiry, and banner/list copy.
 */
class QrScanEngineTest {

    private val manila = ZoneId.of("Asia/Manila")
    // 02:42 UTC = 10:42 AM in Manila.
    private val tenFortyTwo = Instant.parse("2026-12-06T02:42:00Z").toEpochMilli()

    // ---------- decode ----------

    @Test
    fun decodeAcceptsAFullJilnCardPayload() {
        val token = QrTokens.generate()
        val payload = QrTokens.payloadFor(token)
        assertEquals(DecodedQr.Token(token), QrScanEngine.decode(payload))
        assertEquals(DecodedQr.Token(token), QrScanEngine.decode("  $payload\n"))
    }

    @Test
    fun decodeClassifiesJilnPrefixedGarbageAsGarbled() {
        assertEquals(DecodedQr.Garbled, QrScanEngine.decode("JILN1:"))
        assertEquals(DecodedQr.Garbled, QrScanEngine.decode("JILN1:too-short"))
        assertEquals(DecodedQr.Garbled, QrScanEngine.decode("JILN1:has spaces in it!!!!"))
    }

    @Test
    fun decodeTreatsEverythingElseAsForeign() {
        assertEquals(DecodedQr.Foreign, QrScanEngine.decode(null))
        assertEquals(DecodedQr.Foreign, QrScanEngine.decode(""))
        assertEquals(DecodedQr.Foreign, QrScanEngine.decode("   "))
        // A bare token without the prefix is not a card payload.
        assertEquals(DecodedQr.Foreign, QrScanEngine.decode(QrTokens.generate()))
        assertEquals(DecodedQr.Foreign, QrScanEngine.decode("https://example.com/poster"))
        assertEquals(DecodedQr.Foreign, QrScanEngine.decode("JILN2:abcdefghijklmnopqrstuv"))
    }

    // ---------- ScanGate (debounce) ----------

    @Test
    fun gateDropsTheSameCardHeldInFrontOfTheLens() {
        val gate = ScanGate(windowMs = 2_500)
        assertTrue(gate.offer("A", 1_000))
        gate.done()
        // Same payload inside the window: still the same card held up.
        assertFalse(gate.offer("A", 1_100))
        assertFalse(gate.offer("A", 3_499))
        // A different card passes immediately.
        assertTrue(gate.offer("B", 3_499))
        gate.done()
        // Once the window has passed the same card counts again.
        assertTrue(gate.offer("B", 6_000))
    }

    @Test
    fun gateDropsEveryFrameWhileAScanIsBeingWritten() {
        val gate = ScanGate(windowMs = 2_500)
        assertTrue(gate.offer("A", 1_000))
        assertFalse(gate.offer("B", 1_050))
        assertFalse(gate.offer("A", 4_000))
        gate.done()
        assertTrue(gate.offer("B", 4_100))
    }

    @Test
    fun gateForgetAllowsTheSameCardAgainRightAway() {
        val gate = ScanGate(windowMs = 2_500)
        assertTrue(gate.offer("A", 1_000))
        gate.done()
        gate.forget()
        assertTrue(gate.offer("A", 1_500))
    }

    // ---------- DoorLog ----------

    private fun DoorLog.three(): DoorLog =
        record("p1", "Ana", QrScanStatus.PRESENT, atMs = 1_000, checkedInAt = 1_000)
            .record("p2", "Ben", QrScanStatus.ALREADY_PRESENT, atMs = 2_000, checkedInAt = tenFortyTwo)
            .record("p3", "Cora", QrScanStatus.PRESENT, atMs = 3_000, checkedInAt = 3_000)

    @Test
    fun doorLogCountsOnlyScansThatMarkedSomeonePresent() {
        val log = DoorLog().three()
        assertEquals(3, log.entries.size)
        assertEquals(2, log.checkedInCount)
        assertEquals(listOf("Cora", "Ben", "Ana"), log.newestFirst.map { it.name })
        assertEquals(listOf(1L, 2L, 3L), log.entries.map { it.seq })
    }

    @Test
    fun doorLogLastUndoableIsTheNewestPresentScanOnly() {
        val log = DoorLog().three()
        assertEquals("Cora", log.lastUndoable?.name)
        // A later "already present" scan does not take over undo.
        val more = log.record("p2", "Ben", QrScanStatus.ALREADY_PRESENT, atMs = 4_000, checkedInAt = tenFortyTwo)
        assertEquals("Cora", more.lastUndoable?.name)
        // Undoing the last present scan falls back to the previous one.
        val undone = more.withoutSeq(3)
        assertEquals("Ana", undone.lastUndoable?.name)
        assertEquals(1, undone.checkedInCount)
    }

    @Test
    fun onlyPresentScansWithAPersonAreUndoable() {
        val log = DoorLog()
            .record("p1", "Ana", QrScanStatus.ALREADY_PRESENT, atMs = 1_000, checkedInAt = tenFortyTwo)
            .record("p2", "Ben", QrScanStatus.INACTIVE, atMs = 2_000)
            .record("p3", "Cora", QrScanStatus.EXPIRED, atMs = 3_000)
            .record(null, null, QrScanStatus.UNKNOWN, atMs = 4_000)
            .record(null, "No id", QrScanStatus.PRESENT, atMs = 5_000)
        assertTrue(log.entries.none { it.undoable })
        assertNull(log.lastUndoable)
        assertEquals(1, log.checkedInCount)
    }

    @Test
    fun doorLogIsCappedForLongMornings() {
        var log = DoorLog(cap = 5)
        for (i in 1..12) {
            log = log.record("p$i", "Person $i", QrScanStatus.PRESENT, atMs = i * 1_000L, checkedInAt = i * 1_000L)
        }
        assertEquals(5, log.entries.size)
        assertEquals(listOf("Person 8", "Person 9", "Person 10", "Person 11", "Person 12"), log.entries.map { it.name })
        // Sequence numbers keep counting past the cap, so undo targets stay unique.
        assertEquals(12L, log.entries.last().seq)
        assertEquals(5, log.checkedInCount)
    }

    // ---------- Banner and list copy ----------

    @Test
    fun titlesNameTheMemberWhenKnown() {
        assertEquals("Present — Ana", QrScanEngine.titleFor(QrScanStatus.PRESENT, "Ana"))
        assertEquals("Present", QrScanEngine.titleFor(QrScanStatus.PRESENT, null))
        assertEquals("Already present — Ben", QrScanEngine.titleFor(QrScanStatus.ALREADY_PRESENT, "Ben"))
        assertEquals("Card inactive — Cora", QrScanEngine.titleFor(QrScanStatus.INACTIVE, "Cora"))
        assertEquals("Card expired — Dan", QrScanEngine.titleFor(QrScanStatus.EXPIRED, "Dan"))
        assertEquals("Card not recognized", QrScanEngine.titleFor(QrScanStatus.UNKNOWN, "Eve"))
    }

    @Test
    fun messagesAreCalmAndSayWhetherAnythingChanged() {
        assertEquals(
            "Marked present for Sunday Service.",
            QrScanEngine.messageFor(QrScanStatus.PRESENT, "Sunday Service")
        )
        assertEquals(
            "Checked in at 10:42 AM. Nothing changed.",
            QrScanEngine.messageFor(QrScanStatus.ALREADY_PRESENT, "Sunday Service", "10:42 AM")
        )
        assertEquals(
            "Already marked for Sunday Service. Nothing changed.",
            QrScanEngine.messageFor(QrScanStatus.ALREADY_PRESENT, "Sunday Service", null)
        )
        assertEquals(
            "This member is archived, so they were not marked.",
            QrScanEngine.messageFor(QrScanStatus.INACTIVE, "Sunday Service")
        )
        assertEquals(
            "This card is no longer valid. Issue a new card from the member's page.",
            QrScanEngine.messageFor(QrScanStatus.EXPIRED, "Sunday Service")
        )
        assertTrue(
            QrScanEngine.messageFor(QrScanStatus.UNKNOWN, "Sunday Service")
                .startsWith("This QR code is not a current JILN member card.")
        )
    }

    @Test
    fun clockLabelFormatsInTheLocalZone() {
        assertEquals("10:42 AM", QrScanEngine.clockLabel(tenFortyTwo, manila))
        assertNull(QrScanEngine.clockLabel(null, manila))
        assertNull(QrScanEngine.clockLabel(0L, manila))
    }

    @Test
    fun statusLabelsForTheSessionList() {
        assertEquals("Checked in", QrScanEngine.statusLabel(QrScanStatus.PRESENT, tenFortyTwo))
        // The clock time is shown in the device's zone, so build the expectation the same way.
        assertEquals(
            "Already present · ${QrScanEngine.clockLabel(tenFortyTwo)}",
            QrScanEngine.statusLabel(QrScanStatus.ALREADY_PRESENT, tenFortyTwo)
        )
        assertEquals("Already present", QrScanEngine.statusLabel(QrScanStatus.ALREADY_PRESENT, null))
        assertEquals("Inactive card", QrScanEngine.statusLabel(QrScanStatus.INACTIVE, null))
        assertEquals("Expired card", QrScanEngine.statusLabel(QrScanStatus.EXPIRED, null))
        assertEquals("Not recognized", QrScanEngine.statusLabel(QrScanStatus.UNKNOWN, null))
    }

    // ---------- Expiry ----------

    @Test
    fun cardsWithoutAnExpiryNeverExpire() {
        assertFalse(QrCheckIn.isExpired(expiresAt = null, nowMs = Long.MAX_VALUE))
    }

    @Test
    fun aCardExpiresAtItsExpiryInstant() {
        assertFalse(QrCheckIn.isExpired(expiresAt = 2_000L, nowMs = 1_999L))
        assertTrue(QrCheckIn.isExpired(expiresAt = 2_000L, nowMs = 2_000L))
        assertTrue(QrCheckIn.isExpired(expiresAt = 2_000L, nowMs = 2_001L))
    }

    @Test
    fun expiredCardsAreReportedAsExpiredNotPresent() {
        assertEquals(
            QrScanStatus.EXPIRED,
            QrCheckIn.decide(
                tokenFound = true,
                personFound = true,
                personInactive = false,
                alreadyMarkedActive = false,
                tokenExpired = true
            )
        )
        // Expired wins over "already present": no change is made either way.
        assertEquals(
            QrScanStatus.EXPIRED,
            QrCheckIn.decide(
                tokenFound = true,
                personFound = true,
                personInactive = false,
                alreadyMarkedActive = true,
                tokenExpired = true
            )
        )
        // An archived person is still reported as archived.
        assertEquals(
            QrScanStatus.INACTIVE,
            QrCheckIn.decide(
                tokenFound = true,
                personFound = true,
                personInactive = true,
                alreadyMarkedActive = false,
                tokenExpired = true
            )
        )
        // A token that maps to nobody stays unknown, expiry or not.
        assertEquals(
            QrScanStatus.UNKNOWN,
            QrCheckIn.decide(
                tokenFound = false,
                personFound = false,
                personInactive = false,
                alreadyMarkedActive = false,
                tokenExpired = true
            )
        )
    }
}
