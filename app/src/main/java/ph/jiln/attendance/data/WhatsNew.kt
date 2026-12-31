package ph.jiln.attendance.data

/**
 * Short "What's new" list shown once after the app is updated to a build with
 * a newer version code than [AppSettings.lastSeenWhatsNew] (5.5).
 */
object WhatsNew {
    const val VERSION_CODE = 23
    const val VERSION_NAME = "5.0.0"

    val ITEMS: List<String> = listOf(
        "Home is now a command center: today's gathering, Care today, the month pulse chart, a Get started checklist and quick actions.",
        "A Care queue builds follow-up suggestions from attendance history - first-timers, returning guests, absent members and birthdays - with Call, Text, Log contact, Snooze and Done.",
        "Attendance and Scanner 2.0: notes and check-in times, walk-ins, Select mode, multi-step Undo, Review & finish service, and continuous door scanning with a live Checked in strip.",
        "Every export previews before saving from one Preview & export button - attendance sheets, reports, ID cards, report packets and the Pulse CSV.",
        "Report packets preview page by page: swipe, tap a page number, jump with the Cover / Contents / report chips, or pick from the all-pages grid.",
        "Pulse insights, engagement groups and attendance goals; new reports (First-Timer & Retention, Member Attendance Summary, Care & Follow-up Status, Birthday & Milestone Calendar, Data Quality, Gathering & Service Summary, Annual Yearbook) and XLSX export.",
        "Material You wallpaper colors or a custom accent, and a side navigation rail on tablets, foldables and landscape screens.",
        "Leaving the app now asks \"Exit JILN Attendance?\" first - a stray back gesture no longer minimises it.",
        "Sample data (DEMO) with realistic people and services - start with \"Explore with sample data\" and remove it in one tap.",
        "App lock with PIN or fingerprint, privacy mode, share previews, Public copy only where member details exist, help & guides, global search and redacted diagnostics."
    )

    /** True when the dialog should be shown once after an update. */
    fun shouldShow(lastSeenVersionCode: Int, currentVersionCode: Int = VERSION_CODE): Boolean =
        lastSeenVersionCode < currentVersionCode

    /** Lines shown for [versionCode] (the latest list for anything older than it). */
    fun forVersion(versionCode: Int): List<String> = ITEMS
}
