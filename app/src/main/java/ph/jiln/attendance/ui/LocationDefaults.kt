package ph.jiln.attendance.ui

import ph.jiln.attendance.data.AppSettings
import ph.jiln.attendance.data.Location

/**
 * Which location a screen shows before the user picks one.
 *
 * A Team phone belongs to its assigned location, so it starts there; every
 * other phone starts at Main Church. Returns null until settings have
 * loaded, so no screen can settle on Main Church before the assigned
 * location is known. A manual pick always wins (see [resolveSelection]).
 */
object LocationDefaults {

    /** Default location, or null when settings are not loaded or there is no location yet. */
    fun defaultLocationUuid(
        locations: List<Location>,
        settings: AppSettings?
    ): String? {
        if (settings == null || locations.isEmpty()) return null
        val assigned = settings.assignedLocationUuid
            ?.takeIf { settings.deviceRole == "TEAM" }
            ?.takeIf { uuid -> locations.any { it.uuid == uuid } }
        return assigned
            ?: locations.firstOrNull { it.isMainChurch }?.uuid
            ?: locations.first().uuid
    }

    /** The user's pick if there is one, otherwise the default location. */
    fun resolveSelection(
        selectedUuid: String?,
        locations: List<Location>,
        settings: AppSettings?
    ): String? = selectedUuid ?: defaultLocationUuid(locations, settings)
}
