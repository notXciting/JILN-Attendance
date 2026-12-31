package ph.jiln.attendance.data

/**
 * Short "What's new" list shown once after the app is updated to a build with
 * a newer version code than [AppSettings.lastSeenWhatsNew] (5.5).
 */
object WhatsNew {
    const val VERSION_CODE = 17
    const val VERSION_NAME = "5.2.0"

    val ITEMS: List<String> = listOf(
        "Material You: use your wallpaper colors, or pick your own custom accent.",
        "Tablets, foldables and landscape screens get a side navigation rail instead of the bottom bar.",
        "New home-screen widget: this service's count and the next gathering at a glance.",
        "Opt-in reminders on this phone: service day, birthdays, overdue backup and the weekly packet. Off by default.",
        "Share previews: every shared card, text, PDF, QR set and backup file is shown before it is sent.",
        "Public copy is only offered on reports that hold member details.",
        "Onboarding offers “Explore with sample data” — clearly marked DEMO and removable in one tap.",
        "Redacted diagnostics export, an app language selector (English for now) and new help topics."
    )

    /** True when the dialog should be shown once after an update. */
    fun shouldShow(lastSeenVersionCode: Int, currentVersionCode: Int = VERSION_CODE): Boolean =
        lastSeenVersionCode < currentVersionCode

    /** Lines shown for [versionCode] (the latest list for anything older than it). */
    fun forVersion(versionCode: Int): List<String> = ITEMS
}
