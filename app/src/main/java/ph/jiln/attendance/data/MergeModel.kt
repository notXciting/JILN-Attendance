package ph.jiln.attendance.data

import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

/** A field the user can pick from either side when merging two people. */
enum class MergeField(val label: String) {
    NAME("Name"),
    PHONE("Cellphone"),
    BIRTHDATE("Birthdate"),
    NOTES("Notes"),
    PROFILES("Profile")
}

/** Which person a merged field takes its value from. */
enum class MergeSource { SURVIVOR, DUPLICATE }

/** Field-by-field choice for Merge 2.0. Defaults keep the survivor's values. */
data class MergeChoice(
    val name: MergeSource = MergeSource.SURVIVOR,
    val phone: MergeSource = MergeSource.SURVIVOR,
    val birthdate: MergeSource = MergeSource.SURVIVOR,
    val notes: MergeSource = MergeSource.SURVIVOR,
    val profiles: MergeSource = MergeSource.SURVIVOR
) {
    fun sourceFor(field: MergeField): MergeSource = when (field) {
        MergeField.NAME -> name
        MergeField.PHONE -> phone
        MergeField.BIRTHDATE -> birthdate
        MergeField.NOTES -> notes
        MergeField.PROFILES -> profiles
    }

    fun with(field: MergeField, source: MergeSource): MergeChoice = when (field) {
        MergeField.NAME -> copy(name = source)
        MergeField.PHONE -> copy(phone = source)
        MergeField.BIRTHDATE -> copy(birthdate = source)
        MergeField.NOTES -> copy(notes = source)
        MergeField.PROFILES -> copy(profiles = source)
    }

    companion object {
        /** The survivor wins every field. */
        val SURVIVOR_WINS = MergeChoice()
    }
}

/** What the merged person's fields will be, shown beside the choice. */
data class MergedFields(
    val name: String,
    val phone: String,
    val birthdateEpochDay: Long?,
    val notes: String,
    val profile: String,
    val secondaryProfile: String?
)

/**
 * Pure Merge 2.0 rules: stricter duplicate detection (suffixes, accents,
 * spacing, phone digits), the field-by-field merge, and the audit record
 * kept so a merge can be undone for a grace period. No Android types.
 */
object MergeModel {

    /** How long after a merge "Undo merge" stays available. */
    const val UNDO_WINDOW_MILLIS = 7L * 24 * 60 * 60 * 1000

    /** Audits kept on this phone (newest first); older ones are dropped. */
    const val AUDIT_LIMIT = 20

    private val suffixTokens = setOf("jr", "sr", "ii", "iii", "iv")

    /**
     * Name key for duplicate detection: accents stripped, lowercase, only
     * letters and digits, trailing generational suffixes dropped, single
     * spaces. "Maria  Santos, Jr." and "maría santos" both give "maria santos".
     */
    fun normalizeName(raw: String): String {
        val decomposed = Normalizer.normalize(raw.trim(), Normalizer.Form.NFD)
        val plain = decomposed.replace(Regex("\\p{M}+"), "")
        val tokens = plain.lowercase(Locale.ROOT)
            .split(Regex("[^a-z0-9]+"))
            .filter { it.isNotBlank() }
        return tokens.dropLastWhile { it in suffixTokens }.joinToString(" ")
    }

    /** Do these two people look like the same person? Never auto-combines. */
    fun looksLikeDuplicate(a: Person, b: Person): Boolean {
        if (a.uuid == b.uuid) return false
        val an = normalizeName(a.name)
        val bn = normalizeName(b.name)
        if (an.isNotEmpty() && an == bn) return true
        if (MemberDirectory.phonesMatch(a.phone, b.phone)) return true
        return false
    }

    /**
     * The choice a careful volunteer would start from: keep the survivor's
     * values everywhere, and fill the survivor's blanks from the duplicate.
     */
    fun suggestedChoice(survivor: Person, duplicate: Person): MergeChoice {
        var choice = MergeChoice.SURVIVOR_WINS
        if (survivor.name.isBlank() && duplicate.name.isNotBlank()) choice = choice.with(MergeField.NAME, MergeSource.DUPLICATE)
        if (survivor.phone.isBlank() && duplicate.phone.isNotBlank()) choice = choice.with(MergeField.PHONE, MergeSource.DUPLICATE)
        if (survivor.birthdateEpochDay == null && duplicate.birthdateEpochDay != null) {
            choice = choice.with(MergeField.BIRTHDATE, MergeSource.DUPLICATE)
        }
        if (survivor.notes.isBlank() && duplicate.notes.isNotBlank()) choice = choice.with(MergeField.NOTES, MergeSource.DUPLICATE)
        return choice
    }

    /** Resolves the merged field values; an explicit pick of a blank value never erases data. */
    fun preview(survivor: Person, duplicate: Person, choice: MergeChoice): MergedFields {
        val name = when (choice.name) {
            MergeSource.SURVIVOR -> survivor.name.ifBlank { duplicate.name }
            MergeSource.DUPLICATE -> duplicate.name.ifBlank { survivor.name }
        }
        val phone = when (choice.phone) {
            MergeSource.SURVIVOR -> survivor.phone.ifBlank { duplicate.phone }
            MergeSource.DUPLICATE -> duplicate.phone.ifBlank { survivor.phone }
        }
        val birthdate = when (choice.birthdate) {
            MergeSource.SURVIVOR -> survivor.birthdateEpochDay ?: duplicate.birthdateEpochDay
            MergeSource.DUPLICATE -> duplicate.birthdateEpochDay ?: survivor.birthdateEpochDay
        }
        val notes = when (choice.notes) {
            MergeSource.SURVIVOR -> survivor.notes.ifBlank { duplicate.notes }
            MergeSource.DUPLICATE -> duplicate.notes.ifBlank { survivor.notes }
        }
        val profileSource = when (choice.profiles) {
            MergeSource.SURVIVOR -> survivor
            MergeSource.DUPLICATE -> duplicate
        }
        return MergedFields(
            name = name,
            phone = phone,
            birthdateEpochDay = birthdate,
            notes = notes,
            profile = profileSource.profileEnum.code,
            secondaryProfile = profileSource.secondaryProfileEnum?.code
        )
    }

    /**
     * The survivor row after merging [duplicate] into it. Attendance, QR
     * tokens and care records are unioned by the repository; this covers the
     * person's own fields, chosen side by side.
     */
    fun mergePerson(
        survivor: Person,
        duplicate: Person,
        choice: MergeChoice,
        now: Long,
        deviceId: String,
        versionVector: String
    ): Person {
        val fields = preview(survivor, duplicate, choice)
        // A person with a member record on either side stays a member.
        val status = if (!survivor.isGuest || !duplicate.isGuest) PersonStatus.MEMBER.name else survivor.status
        // Nickname follows whichever name side was chosen; a blank never wins.
        val preferredName = when (choice.name) {
            MergeSource.SURVIVOR -> survivor.preferredName?.ifBlank { null } ?: duplicate.preferredName?.ifBlank { null }
            MergeSource.DUPLICATE -> duplicate.preferredName?.ifBlank { null } ?: survivor.preferredName?.ifBlank { null }
        }
        return survivor.copy(
            name = fields.name.trim(),
            preferredName = preferredName,
            phone = fields.phone.trim(),
            birthdateEpochDay = fields.birthdateEpochDay,
            manualAge = if (fields.birthdateEpochDay != null) null else
                (if (choice.birthdate == MergeSource.DUPLICATE) duplicate.manualAge else survivor.manualAge) ?: duplicate.manualAge,
            gender = survivor.gender ?: duplicate.gender,
            profile = fields.profile,
            secondaryProfile = fields.secondaryProfile,
            status = status,
            homeLocationUuid = survivor.homeLocationUuid ?: duplicate.homeLocationUuid,
            notes = fields.notes,
            createdAt = minOf(survivor.createdAt, duplicate.createdAt),
            updatedAt = now,
            updatedByDevice = deviceId,
            versionVector = versionVector
        )
    }

    // ---------- Snapshots used for undo ----------

    fun personToJson(p: Person): JSONObject = JSONObject().apply {
        put("uuid", p.uuid)
        put("name", p.name)
        put("preferredName", p.preferredName ?: JSONObject.NULL)
        put("phone", p.phone)
        put("birthdateEpochDay", p.birthdateEpochDay ?: JSONObject.NULL)
        put("manualAge", p.manualAge ?: JSONObject.NULL)
        put("gender", p.gender ?: JSONObject.NULL)
        put("profile", p.profile)
        put("secondaryProfile", p.secondaryProfile ?: JSONObject.NULL)
        put("status", p.status)
        put("homeLocationUuid", p.homeLocationUuid ?: JSONObject.NULL)
        put("notes", p.notes)
        put("isArchived", p.isArchived)
        put("archivedAt", p.archivedAt ?: JSONObject.NULL)
        put("createdAt", p.createdAt)
        put("updatedAt", p.updatedAt)
        put("updatedByDevice", p.updatedByDevice)
        put("versionVector", p.versionVector)
        put("deletedAt", p.deletedAt ?: JSONObject.NULL)
        put("mergedIntoUuid", p.mergedIntoUuid ?: JSONObject.NULL)
    }

    fun personFromJson(obj: JSONObject): Person = Person(
        uuid = obj.optString("uuid"),
        name = obj.optString("name"),
        phone = obj.optString("phone", ""),
        birthdateEpochDay = optLong(obj, "birthdateEpochDay"),
        manualAge = optLong(obj, "manualAge")?.toInt(),
        gender = optStringOrNull(obj, "gender"),
        profile = Profile.fromCode(obj.optString("profile", "FT")).code,
        secondaryProfile = optStringOrNull(obj, "secondaryProfile"),
        status = PersonStatus.fromName(optStringOrNull(obj, "status")).name,
        homeLocationUuid = optStringOrNull(obj, "homeLocationUuid"),
        notes = obj.optString("notes", ""),
        isArchived = obj.optBoolean("isArchived", false),
        archivedAt = optLong(obj, "archivedAt"),
        createdAt = obj.optLong("createdAt", 0L),
        updatedAt = obj.optLong("updatedAt", 0L),
        updatedByDevice = obj.optString("updatedByDevice", LEGACY_DEVICE_ID),
        versionVector = obj.optString("versionVector", ""),
        deletedAt = optLong(obj, "deletedAt"),
        mergedIntoUuid = optStringOrNull(obj, "mergedIntoUuid"),
        preferredName = optStringOrNull(obj, "preferredName")
    )

    fun attendanceToJson(r: AttendanceRecord): JSONObject = JSONObject().apply {
        put("uuid", r.uuid)
        put("personUuid", r.personUuid)
        put("gatheringUuid", r.gatheringUuid)
        put("role", r.role)
        put("status", r.status)
        put("checkedInAt", r.checkedInAt ?: JSONObject.NULL)
        put("method", r.method)
        put("note", r.note ?: JSONObject.NULL)
        put("createdAt", r.createdAt)
        put("updatedAt", r.updatedAt)
        put("updatedByDevice", r.updatedByDevice)
        put("versionVector", r.versionVector)
        put("deletedAt", r.deletedAt ?: JSONObject.NULL)
    }

    fun attendanceFromJson(obj: JSONObject): AttendanceRecord = AttendanceRecord(
        uuid = obj.optString("uuid"),
        personUuid = obj.optString("personUuid"),
        gatheringUuid = obj.optString("gatheringUuid"),
        role = AttendanceRole.fromName(obj.optString("role", "ATTENDEE")).name,
        status = AttendanceStatus.fromName(obj.optString("status", "PRESENT")).name,
        checkedInAt = optLong(obj, "checkedInAt"),
        method = AttendanceMethod.fromName(obj.optString("method", "MANUAL")).name,
        note = optStringOrNull(obj, "note"),
        createdAt = obj.optLong("createdAt", 0L),
        updatedAt = obj.optLong("updatedAt", 0L),
        updatedByDevice = obj.optString("updatedByDevice", LEGACY_DEVICE_ID),
        versionVector = obj.optString("versionVector", ""),
        deletedAt = optLong(obj, "deletedAt")
    )

    private fun optLong(obj: JSONObject, key: String): Long? =
        if (obj.isNull(key) || !obj.has(key)) null else obj.optLong(key)

    private fun optStringOrNull(obj: JSONObject, key: String): String? =
        if (obj.isNull(key) || !obj.has(key)) null else obj.optString(key).ifBlank { null }
}

/** Local JSON array of strings helper for the merge snapshots. */
private fun jsonArrayOf(list: List<String>): JSONArray {
    val arr = JSONArray()
    for (s in list) arr.put(s)
    return arr
}

/**
 * One merge record: who was merged into whom, when, by which phone, and the
 * snapshot needed to undo it. Kept locally (not in backups) for the grace
 * period; contains no credentials.
 */
data class MergeAudit(
    val uuid: String,
    val survivorUuid: String,
    val duplicateUuid: String,
    val survivorName: String,
    val duplicateName: String,
    val mergedAt: Long,
    val mergedByDevice: String,
    val undoneAt: Long? = null,
    val undoPayload: String? = null
) {
    /** Undo stays available for [MergeModel.UNDO_WINDOW_MILLIS] while not yet undone. */
    fun canUndo(now: Long): Boolean =
        undoneAt == null && !undoPayload.isNullOrBlank() &&
            now >= mergedAt - 60_000L && now - mergedAt <= MergeModel.UNDO_WINDOW_MILLIS

    fun toJson(): JSONObject = JSONObject().apply {
        put("uuid", uuid)
        put("survivorUuid", survivorUuid)
        put("duplicateUuid", duplicateUuid)
        put("survivorName", survivorName)
        put("duplicateName", duplicateName)
        put("mergedAt", mergedAt)
        put("mergedByDevice", mergedByDevice)
        put("undoneAt", undoneAt ?: JSONObject.NULL)
        put("undoPayload", undoPayload ?: JSONObject.NULL)
    }

    companion object {
        fun fromJson(obj: JSONObject): MergeAudit? {
            val uuid = obj.optString("uuid").trim()
            val survivorUuid = obj.optString("survivorUuid").trim()
            val duplicateUuid = obj.optString("duplicateUuid").trim()
            if (uuid.isEmpty() || survivorUuid.isEmpty() || duplicateUuid.isEmpty()) return null
            return MergeAudit(
                uuid = uuid,
                survivorUuid = survivorUuid,
                duplicateUuid = duplicateUuid,
                survivorName = obj.optString("survivorName"),
                duplicateName = obj.optString("duplicateName"),
                mergedAt = obj.optLong("mergedAt", 0L),
                mergedByDevice = obj.optString("mergedByDevice", LEGACY_DEVICE_ID),
                undoneAt = if (obj.isNull("undoneAt") || !obj.has("undoneAt")) null else obj.optLong("undoneAt"),
                undoPayload = if (obj.isNull("undoPayload") || !obj.has("undoPayload")) null else obj.optString("undoPayload")
            )
        }

        /** Parses the stored JSON array; a broken blob yields an empty list, never a crash. */
        fun listFromJson(raw: String?): List<MergeAudit> {
            if (raw.isNullOrBlank()) return emptyList()
            return runCatching {
                val arr = JSONArray(raw)
                val out = mutableListOf<MergeAudit>()
                for (i in 0 until arr.length()) {
                    val obj = arr.optJSONObject(i) ?: continue
                    fromJson(obj)?.let { out += it }
                }
                out
            }.getOrDefault(emptyList())
        }

        fun listToJson(list: List<MergeAudit>): String {
            val arr = JSONArray()
            for (a in list) arr.put(a.toJson())
            return arr.toString()
        }
    }
}

/**
 * Everything a merge changed, captured before the change so Undo can put it
 * back: both people's rows and every row moved between them.
 */
data class MergeUndoPayload(
    val duplicatePersonJson: String,
    val survivorPriorJson: String,
    val movedTokenUuids: List<String>,
    /** The duplicate's attendance rows exactly as they were before the merge. */
    val dupAttendanceJson: List<String>,
    /** The survivor's attendance rows that existed before the merge. */
    val survivorPriorAttendanceJson: List<String>,
    /** New canonical survivor rows created from the duplicate's rows. */
    val createdAttendanceUuids: List<String>,
    val movedTaskUuids: List<String>,
    val movedLogUuids: List<String>
) {
    fun toJson(): JSONObject = JSONObject().apply {
        put("duplicatePersonJson", duplicatePersonJson)
        put("survivorPriorJson", survivorPriorJson)
        put("movedTokenUuids", jsonArrayOf(movedTokenUuids))
        put("dupAttendanceJson", jsonArrayOf(dupAttendanceJson))
        put("survivorPriorAttendanceJson", jsonArrayOf(survivorPriorAttendanceJson))
        put("createdAttendanceUuids", jsonArrayOf(createdAttendanceUuids))
        put("movedTaskUuids", jsonArrayOf(movedTaskUuids))
        put("movedLogUuids", jsonArrayOf(movedLogUuids))
    }

    companion object {
        fun fromJson(text: String): MergeUndoPayload? = runCatching {
            val obj = JSONObject(text)
            MergeUndoPayload(
                duplicatePersonJson = obj.optString("duplicatePersonJson"),
                survivorPriorJson = obj.optString("survivorPriorJson"),
                movedTokenUuids = strings(obj.optJSONArray("movedTokenUuids")),
                dupAttendanceJson = strings(obj.optJSONArray("dupAttendanceJson")),
                survivorPriorAttendanceJson = strings(obj.optJSONArray("survivorPriorAttendanceJson")),
                createdAttendanceUuids = strings(obj.optJSONArray("createdAttendanceUuids")),
                movedTaskUuids = strings(obj.optJSONArray("movedTaskUuids")),
                movedLogUuids = strings(obj.optJSONArray("movedLogUuids"))
            )
        }.getOrNull()

        private fun strings(arr: JSONArray?): List<String> {
            if (arr == null) return emptyList()
            val out = ArrayList<String>(arr.length())
            for (i in 0 until arr.length()) out += arr.optString(i)
            return out
        }
    }
}
