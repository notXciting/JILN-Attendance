package ph.jiln.attendance.data

/**
 * Short "What's new" list shown once after the app is updated to a build with
 * a newer version code than [AppSettings.lastSeenWhatsNew] (5.5).
 */
object WhatsNew {
    const val VERSION_CODE = 21
    const val VERSION_NAME = "5.2.4"

    val ITEMS: List<String> = listOf(
        "Report previews only show the share-card button where a picture card makes sense: Attendance Trends, Overall Attendance Report and Annual Yearbook. Monthly Attendance Summary, Sunday Service Report and the rest keep Print and Share.",
        "Report presets only appear where they help: Overall, Roster, Follow-up, Member Attendance Summary and Gathering & Service Summary keep them; single-period reports like Monthly Attendance Summary no longer show a preset card.",
        "Every export previews first from one button: sheets, reports, ID cards and report packets open the preview, and the file is only saved from there.",
        "Report packets preview page by page: swipe, tap a page number, jump with the Cover / Contents / report chips, or pick from the all-pages grid.",
        "Leaving the app now asks \"Exit JILN Attendance?\" first - a stray back gesture no longer minimises it.",
        "Material You: use your wallpaper colors, or pick your own custom accent.",
        "Tablets, foldables and landscape screens get a side navigation rail instead of the bottom bar.",
        "Share previews: shared cards and text are drawn on screen before anything leaves the phone.",
        "Public copy is only offered on reports that hold member details.",
        "Onboarding offers \"Explore with sample data\" - clearly marked DEMO and removable in one tap."
    )

    /** True when the dialog should be shown once after an update. */
    fun shouldShow(lastSeenVersionCode: Int, currentVersionCode: Int = VERSION_CODE): Boolean =
        lastSeenVersionCode < currentVersionCode

    /** Lines shown for [versionCode] (the latest list for anything older than it). */
    fun forVersion(versionCode: Int): List<String> = ITEMS
}
