package ph.jiln.attendance.data

/**
 * Pure decision for one door scan, before any attendance mark is written.
 * The camera/QR decoding itself is not testable here; this is the part that
 * decides what a decoded token means.
 */
object QrCheckIn {

    fun decide(
        tokenFound: Boolean,
        personFound: Boolean,
        personInactive: Boolean,
        alreadyMarkedActive: Boolean,
        tokenExpired: Boolean = false,
        gatheringLocked: Boolean = false
    ): QrScanStatus = when {
        !tokenFound || !personFound -> QrScanStatus.UNKNOWN
        gatheringLocked -> QrScanStatus.LOCKED
        personInactive -> QrScanStatus.INACTIVE
        tokenExpired -> QrScanStatus.EXPIRED
        alreadyMarkedActive -> QrScanStatus.ALREADY_PRESENT
        else -> QrScanStatus.PRESENT
    }

    /** A card stops working at [expiresAt] (epoch millis); null never expires. */
    fun isExpired(expiresAt: Long?, nowMs: Long): Boolean =
        expiresAt != null && expiresAt <= nowMs
}
