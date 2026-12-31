package ph.jiln.attendance.data

/**
 * Pure routing table for the static launcher shortcuts (long-press the app
 * icon). `res/xml/shortcuts.xml` opens MainActivity with a `jiln://shortcut/…`
 * data URI; [targetForData] turns that URI into a [Target] and [scanTarget]
 * picks the gathering the "Scan QR" shortcut should open.
 *
 * Kept free of Android types so it is JVM-testable.
 */
object ShortcutRoutes {

    enum class Target { TAKE_ATTENDANCE, SCAN_QR, ADD_MEMBER }

    const val DATA_TAKE_ATTENDANCE = "jiln://shortcut/attendance"
    const val DATA_SCAN_QR = "jiln://shortcut/scan"
    const val DATA_ADD_MEMBER = "jiln://shortcut/add-member"

    /** Maps a shortcut intent data URI back to its target; unknown URIs are ignored. */
    fun targetForData(data: String?): Target? =
        when (data?.trim()?.lowercase()) {
            DATA_TAKE_ATTENDANCE -> Target.TAKE_ATTENDANCE
            DATA_SCAN_QR -> Target.SCAN_QR
            DATA_ADD_MEMBER -> Target.ADD_MEMBER
            else -> null
        }

    /** The data URI written into `shortcuts.xml` for each target. */
    fun dataFor(target: Target): String =
        when (target) {
            Target.TAKE_ATTENDANCE -> DATA_TAKE_ATTENDANCE
            Target.SCAN_QR -> DATA_SCAN_QR
            Target.ADD_MEMBER -> DATA_ADD_MEMBER
        }

    /**
     * The gathering the door scanner should open: today's earliest gathering
     * at the phone's location, else the next upcoming one. Deleted gatherings
     * and other locations are ignored; null means "no gathering to scan yet"
     * (the caller falls back to the Attendance tab).
     */
    fun scanTarget(
        gatherings: List<Gathering>,
        locationUuid: String?,
        todayEpochDay: Long
    ): Gathering? {
        val active = gatherings.filter {
            it.deletedAt == null && (locationUuid == null || it.locationUuid == locationUuid)
        }
        val order = compareBy<Gathering>({ it.dateEpochDay }, { it.timeMinutes ?: Int.MAX_VALUE }, { it.title })
        val today = active.filter { it.dateEpochDay == todayEpochDay }.sortedWith(order)
        if (today.isNotEmpty()) return today.first()
        return active.filter { it.dateEpochDay > todayEpochDay }.sortedWith(order).firstOrNull()
    }
}
