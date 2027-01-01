package ph.jiln.attendance.data

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/**
 * What a decoded QR payload is, before the database is asked anything.
 */
sealed interface DecodedQr {
    /** A well-formed JILN member card; [token] is the stored token. */
    data class Token(val token: String) : DecodedQr

    /** Starts with the JILN prefix but the token inside is garbled or cut short. */
    data object Garbled : DecodedQr

    /** Not a JILN card at all (poster, shirt, another app's code). */
    data object Foreign : DecodedQr
}

/** One line in the door session list ("Checked in"). */
data class DoorEntry(
    val seq: Long,
    val personUuid: String?,
    val name: String?,
    val status: QrScanStatus,
    val atMs: Long,
    val checkedInAt: Long? = null
) {
    /**
     * Only a scan that marked the person present can be undone. "Already
     * present", inactive, expired and unknown scans changed nothing.
     */
    val undoable: Boolean get() = status == QrScanStatus.PRESENT && personUuid != null
}

/**
 * The door session: every outcome of this sitting, newest last. Capped so a
 * long morning of scanning never grows memory without bound. Pure JVM.
 */
data class DoorLog(
    val entries: List<DoorEntry> = emptyList(),
    val cap: Int = DEFAULT_CAP
) {
    /** People this session marked present (an absent-then-present row counts). */
    val checkedInCount: Int get() = entries.count { it.status == QrScanStatus.PRESENT }

    /** Entries newest first, the order the door list shows them. */
    val newestFirst: List<DoorEntry> get() = entries.asReversed()

    /** The most recent scan that actually marked someone present, if any. */
    val lastUndoable: DoorEntry? get() = entries.lastOrNull { it.undoable }

    fun record(
        personUuid: String?,
        name: String?,
        status: QrScanStatus,
        atMs: Long,
        checkedInAt: Long? = null
    ): DoorLog {
        val nextSeq = (entries.maxOfOrNull { it.seq } ?: 0L) + 1L
        val entry = DoorEntry(nextSeq, personUuid, name, status, atMs, checkedInAt)
        return copy(entries = (entries + entry).takeLast(cap))
    }

    /** Drops the entry that [undoQrCheckIn] just reverted. */
    fun withoutSeq(seq: Long): DoorLog = copy(entries = entries.filterNot { it.seq == seq })

    companion object {
        const val DEFAULT_CAP = 100
    }
}

/**
 * Debounces the camera. The same payload seen again inside the window is a
 * card still held in front of the lens, not a new scan. A different card
 * passes immediately; so does the same card once the window has passed.
 *
 * While a scan is being written ([busy]) every frame is dropped, exactly
 * like the old "processing" flag. Pure JVM so bursts are unit-testable.
 */
class ScanGate(private val windowMs: Long = QrScanEngine.RESCAN_WINDOW_MS) {
    private var lastPayload: String? = null
    private var lastAtMs: Long = Long.MIN_VALUE
    private var inFlight = false

    /** True when the camera frame with [payload] at [nowMs] should be handled. */
    fun offer(payload: String, nowMs: Long): Boolean {
        if (inFlight) return false
        val sameCardHeld = payload == lastPayload && nowMs - lastAtMs < windowMs
        if (sameCardHeld) return false
        lastPayload = payload
        lastAtMs = nowMs
        inFlight = true
        return true
    }

    /** The scan finished (written, or rejected before writing); scanning resumes. */
    fun done() {
        inFlight = false
    }

    /** Allows the same card to be scanned again right away. */
    fun forget() {
        lastPayload = null
        lastAtMs = Long.MIN_VALUE
    }
}

/**
 * Pure scan helpers for the door scanner (Scanner 2.0): payload classification,
 * debounce, session bookkeeping, banner copy and time labels. The camera and
 * ML Kit decoding stay in the UI layer; everything decided from the payload
 * lives here so it can be unit-tested on the JVM.
 */
object QrScanEngine {

    /** Same card seen again inside this window is ignored (held-up card). */
    const val RESCAN_WINDOW_MS = 2_500L

    private val clockFormat = DateTimeFormatter.ofPattern("h:mm a", Locale.US)

    fun decode(payload: String?): DecodedQr {
        val raw = payload?.trim().orEmpty()
        if (raw.isEmpty()) return DecodedQr.Foreign
        if (!raw.startsWith(QrTokens.PAYLOAD_PREFIX)) return DecodedQr.Foreign
        val token = QrTokens.tokenFromPayload(raw)
        return if (token != null) DecodedQr.Token(token) else DecodedQr.Garbled
    }

    /** "10:42 AM" in [zone], or null when there is no time to show. */
    fun clockLabel(atMs: Long?, zone: ZoneId = ZoneId.systemDefault()): String? {
        if (atMs == null || atMs <= 0L) return null
        return Instant.ofEpochMilli(atMs).atZone(zone).format(clockFormat)
    }

    fun titleFor(status: QrScanStatus, name: String?): String = when (status) {
        QrScanStatus.PRESENT -> "Present${name?.let { " — $it" }.orEmpty()}"
        QrScanStatus.ALREADY_PRESENT -> "Already present${name?.let { " — $it" }.orEmpty()}"
        QrScanStatus.INACTIVE -> "Card inactive${name?.let { " — $it" }.orEmpty()}"
        QrScanStatus.LOCKED -> "Past gathering is read-only"
        QrScanStatus.EXPIRED -> "Card expired${name?.let { " — $it" }.orEmpty()}"
        QrScanStatus.UNKNOWN -> "Card not recognized"
    }

    /**
     * Calm one-line explanation for the banner under [status].
     * [timeLabel] is the check-in clock time, when one is known.
     */
    fun messageFor(
        status: QrScanStatus,
        gatheringLabel: String,
        timeLabel: String? = null
    ): String = when (status) {
        QrScanStatus.PRESENT -> "Marked present for $gatheringLabel."
        QrScanStatus.ALREADY_PRESENT ->
            if (timeLabel != null) "Checked in at $timeLabel. Nothing changed."
            else "Already marked for $gatheringLabel. Nothing changed."
        QrScanStatus.INACTIVE -> "This member is archived, so they were not marked."
        QrScanStatus.LOCKED -> "This gathering is dated before today and past attendance is locked, so nothing was marked. Turn the lock off in Attendance or Settings to change past attendance."
        QrScanStatus.EXPIRED -> "This card is no longer valid. Issue a new card from the member's page."
        QrScanStatus.UNKNOWN ->
            "This QR code is not a current JILN member card. Ask if they have a newer card, or mark them by search."
    }

    /** Short label for one line of the session list. */
    fun statusLabel(status: QrScanStatus, checkedInAt: Long?): String = when (status) {
        QrScanStatus.PRESENT -> "Checked in"
        QrScanStatus.ALREADY_PRESENT ->
            clockLabel(checkedInAt)?.let { "Already present · $it" } ?: "Already present"
        QrScanStatus.INACTIVE -> "Inactive card"
        QrScanStatus.LOCKED -> "Read-only past"
        QrScanStatus.EXPIRED -> "Expired card"
        QrScanStatus.UNKNOWN -> "Not recognized"
    }
}

/** What "Retire and reissue all cards" did. */
data class QrReissueSummary(
    val membersReissued: Int,
    val cardsInvalidated: Int
)
