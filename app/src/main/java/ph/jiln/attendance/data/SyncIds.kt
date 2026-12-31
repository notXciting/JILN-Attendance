package ph.jiln.attendance.data

import java.nio.charset.StandardCharsets
import java.security.MessageDigest
import java.util.UUID

/**
 * Deterministic identity helpers. Every phone derives the same UUID for the
 * same namespaced key, so offline creates of the *same logical record*
 * converge instead of duplicating.
 *
 * Sunday-gathering rule (approved fix 4):
 * - Only the FIRST Sunday service at a location+date is canonical and gets
 *   [sundayGatheringUuid]. Additional services use fresh random UUIDs.
 * - If a canonical gathering's date or location changes, it moves to a
 *   random immutable UUID and releases the canonical ID. The canonical ID
 *   is freed (its old row tombstones) so it can never silently overwrite a
 *   different service; a later create at the old date/location may reuse the
 *   canonical ID only after the moved row is tombstoned under it.
 */
object SyncIds {

    private val NS_LOCATION = namespace("location")
    private val NS_TYPE = namespace("gathering-type")
    private val NS_SUNDAY_GATHERING = namespace("first-sunday-gathering")
    private val NS_ATTENDANCE = namespace("attendance")
    private val NS_PRESET = namespace("report-preset")
    private val NS_TASK = namespace("follow-up-task")

    fun newUuid(): String = UUID.randomUUID().toString()

    // --- Fixed/seeded records: identical on every phone -------------------

    val mainChurchUuid: String get() = uuidV5(NS_LOCATION, "main-church")
    val topasSogodUuid: String get() = uuidV5(NS_LOCATION, "topas-sogod")
    val stoDomingoUuid: String get() = uuidV5(NS_LOCATION, "sto-domingo")
    val dolorosaUuid: String get() = uuidV5(NS_LOCATION, "dolorosa")

    val sundayServiceTypeUuid: String get() = uuidV5(NS_TYPE, "sunday-service")
    val prayerMeetingTypeUuid: String get() = uuidV5(NS_TYPE, "prayer-meeting")
    val tithersNightTypeUuid: String get() = uuidV5(NS_TYPE, "tithers-night")
    val anniversaryTypeUuid: String get() = uuidV5(NS_TYPE, "anniversary")
    val christmasPartyTypeUuid: String get() = uuidV5(NS_TYPE, "christmas-party")
    val otherTypeUuid: String get() = uuidV5(NS_TYPE, "other")

    // --- Gatherings ---------------------------------------------------------

    /** Canonical (first) Sunday service for [locationUuid] on [dateEpochDay]. */
    fun sundayGatheringUuid(locationUuid: String, dateEpochDay: Long): String =
        uuidV5(NS_SUNDAY_GATHERING, "$locationUuid:$dateEpochDay")

    fun isCanonicalSundayGathering(
        gatheringUuid: String,
        locationUuid: String,
        dateEpochDay: Long
    ): Boolean = gatheringUuid == sundayGatheringUuid(locationUuid, dateEpochDay)

    /**
     * decides the UUID for a Sunday-service gathering being saved.
     * - Editing an existing gathering keeping the same location+date keeps
     *   its UUID (canonical or random).
     * - Moving a canonical gathering to a different location/date frees the
     *   old canonical ID and assigns a fresh random UUID, so the move can
     *   never overwrite the service now holding the canonical ID.
     * - Creating the first Sunday service at a location+date is canonical.
     * - Creating an additional Sunday service is random.
     */
    fun uuidForSundayGathering(
        existingUuid: String?,
        existingLocationUuid: String?,
        existingDateEpochDay: Long?,
        locationUuid: String,
        dateEpochDay: Long,
        canonicalOccupiedByOther: Boolean,
        randomUuid: () -> String = { newUuid() }
    ): String {
        if (existingUuid != null &&
            existingLocationUuid == locationUuid &&
            existingDateEpochDay == dateEpochDay
        ) {
            return existingUuid
        }
        val movedFromCanonical = existingUuid != null &&
            existingLocationUuid != null && existingDateEpochDay != null &&
            isCanonicalSundayGathering(existingUuid, existingLocationUuid, existingDateEpochDay) &&
            (existingLocationUuid != locationUuid || existingDateEpochDay != dateEpochDay)
        if (movedFromCanonical) return randomUuid()
        return if (canonicalOccupiedByOther) randomUuid()
        else sundayGatheringUuid(locationUuid, dateEpochDay)
    }

    // --- Attendance -----------------------------------------------------------

    /** One mark per person per gathering, identical on every phone. */
    fun attendanceUuid(personUuid: String, gatheringUuid: String): String =
        uuidV5(NS_ATTENDANCE, "$personUuid:$gatheringUuid")

    fun newPresetUuid(): String = uuidV5(NS_PRESET, newUuid())

    // --- Care Queue (schema v6) ----------------------------------------------

    /**
     * Deterministic task id for a rule-generated follow-up: the same kind,
     * person and anchor date on two phones produces the same row.
     */
    fun followUpTaskUuid(kind: String, personUuid: String, anchorEpochDay: Long?): String =
        uuidV5(NS_TASK, "${kind.uppercase()}:$personUuid:${anchorEpochDay ?: "-"}")

    /** Id for a hand-made task (v5 of a fresh random UUID). */
    fun newTaskUuid(): String = uuidV5(NS_TASK, newUuid())

    /** Deterministic v5-style UUID (SHA-1, name-based). Stable across phones. */
    fun uuidV5(namespace: UUID, name: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(
            uuidBytes(namespace) + name.toByteArray(StandardCharsets.UTF_8)
        )
        digest[6] = ((digest[6].toInt() and 0x0f) or 0x50).toByte()
        digest[8] = ((digest[8].toInt() and 0x3f) or 0x80).toByte()
        fun hex(bytes: ByteArray, from: Int, to: Int): String =
            bytes.copyOfRange(from, to).joinToString("") { "%02x".format(it) }
        return "${hex(digest, 0, 4)}-${hex(digest, 4, 6)}-${hex(digest, 6, 8)}-" +
            "${hex(digest, 8, 10)}-${hex(digest, 10, 16)}"
    }

    private fun namespace(name: String): UUID =
        UUID.fromString(uuidV5Raw("ph.jiln.attendance.sync", name))

    private fun uuidV5Raw(namespaceName: String, name: String): String {
        val digest = MessageDigest.getInstance("SHA-1").digest(
            (namespaceName + ":" + name).toByteArray(StandardCharsets.UTF_8)
        )
        digest[6] = ((digest[6].toInt() and 0x0f) or 0x50).toByte()
        digest[8] = ((digest[8].toInt() and 0x3f) or 0x80).toByte()
        fun hex(bytes: ByteArray, from: Int, to: Int): String =
            bytes.copyOfRange(from, to).joinToString("") { "%02x".format(it) }
        return "${hex(digest, 0, 4)}-${hex(digest, 4, 6)}-${hex(digest, 6, 8)}-" +
            "${hex(digest, 8, 10)}-${hex(digest, 10, 16)}"
    }

    private fun uuidBytes(uuid: UUID): ByteArray {
        val buffer = java.nio.ByteBuffer.allocate(16)
        buffer.putLong(uuid.mostSignificantBits)
        buffer.putLong(uuid.leastSignificantBits)
        return buffer.array()
    }
}

/** Legacy device identifier used before sync identity exists on a phone. */
const val LEGACY_DEVICE_ID = "legacy-device"
