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
        alreadyMarkedActive: Boolean
    ): QrScanStatus = when {
        !tokenFound || !personFound -> QrScanStatus.UNKNOWN
        personInactive -> QrScanStatus.INACTIVE
        alreadyMarkedActive -> QrScanStatus.ALREADY_PRESENT
        else -> QrScanStatus.PRESENT
    }
}
