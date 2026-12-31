package ph.jiln.attendance.data

/**
 * Short "What's new" list shown once after the app is updated to a build with
 * a newer version code than [AppSettings.lastSeenWhatsNew] (5.5).
 */
object WhatsNew {
    const val VERSION_CODE = 18
    const val VERSION_NAME = "5.2.1"

    val ITEMS: List<String> = listOf(
        "Material You: use your wallpaper colors, or pick your own custom accent.",
        "Tablets, foldables and landscape screens get a side navigation rail instead of the bottom bar.",
        "Every export previews first: reports, Pulse CSV, gathering lists, and ID card images swipe through each member's card.",
        "Share previews: shared cards and text are drawn on screen before anything leaves the phone.",
        "Public copy is only offered on reports that hold member details.",
        "Onboarding offers \"Explore with sample data\" - clearly marked DEMO and removable in one tap.",
        "Redacted diagnostics export, an app language selector (English for now) and new help topics."
    )

    /** True when the dialog should be shown once after an update. */
    fun shouldShow(lastSeenVersionCode: Int, currentVersionCode: Int = VERSION_CODE): Boolean =
        lastSeenVersionCode < currentVersionCode

    /** Lines shown for [versionCode] (the latest list for anything older than it). */
    fun forVersion(versionCode: Int): List<String> = ITEMS
}
