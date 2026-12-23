package ph.jiln.attendance.data

/**
 * Rules for first-run setup and for restoring a backup on a phone that
 * serves exactly one location.
 */
object SetupRules {

    /** A typed location name must be usable as a display name. */
    fun locationNameError(raw: String): String? {
        val name = raw.trim()
        return when {
            name.isEmpty() -> "Type a location name first."
            name.length < 2 -> "The location name needs at least 2 characters."
            else -> null
        }
    }

    /**
     * This phone serves exactly one location, so a backup carrying several
     * locations is rejected with an explanation instead of being restored.
     */
    fun backupLocationError(locationNames: List<String>): String? {
        if (locationNames.size <= 1) return null
        val listed = locationNames.joinToString(", ")
        return "This backup contains ${locationNames.size} locations ($listed). " +
            "This app serves one location per phone, so it cannot be restored here. " +
            "Use a backup made on a phone with a single location."
    }
}
