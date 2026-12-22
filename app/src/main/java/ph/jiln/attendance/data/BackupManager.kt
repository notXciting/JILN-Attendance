package ph.jiln.attendance.data

import android.content.Context
import android.net.Uri
import org.json.JSONArray
import org.json.JSONObject
import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

data class BackupSummary(
    val memberCount: Int,
    val archivedCount: Int,
    val attendanceCount: Int,
    val exportedAtMillis: Long,
    val version: Int = 1
)

/**
 * User settings carried in a backup file. Every field is nullable: a backup
 * without a settings block (or with a partial one) leaves that setting
 * untouched on restore. The chosen folder is deliberately not included —
 * Android folder permission is device-specific.
 */
data class BackupSettings(
    val themeMode: ThemeMode? = null,
    val accent: AccentTheme? = null,
    val textSize: TextSizeOption? = null,
    val uiSize: UiSizeOption? = null,
    val tabLabelMode: TabLabelMode? = null,
    val autoBackup: Boolean? = null,
    val autoBackupFrequency: BackupFrequency? = null,
    val keepBackups: Int? = null
)

/** Full Phase 1 backup/restore payload (v2 file format; v1 files convert in). */
data class BackupPayload(
    val version: Int,
    val locations: List<Location>,
    val gatheringTypes: List<GatheringType>,
    val people: List<Person>,
    val qrTokens: List<PersonQrToken>,
    val gatherings: List<Gathering>,
    val attendance: List<AttendanceRecord>,
    val syncEpoch: String? = null,
    val settings: BackupSettings? = null
)

class BackupException(message: String) : Exception(message)

/**
 * Human-readable JSON backups stored in the folder the user picked.
 *
 * v2 format:
 * { "app": "JILNAttendance", "version": 2, "exportedAt": <epochMillis>,
 *   "syncEpoch": "<uuid>", "locations": [...], "gatheringTypes": [...],
 *   "people": [...], "qrTokens": [...], "gatherings": [...],
 *   "attendance": [...], "settings": { ... } }
 *
 * v1 format (still accepted on restore and converted to the v3 schema):
 * { "app": "JILNAttendance", "version": 1, "exportedAt": <epochMillis>,
 *   "members": [...], "attendance": [ {"memberId":1,"date":"2026-12-13"} ],
 *   "settings": { ... } }
 */
class BackupManager(private val context: Context) {

    companion object {
        const val BACKUPS_DIR = "Backups"
        const val EXPORTS_DIR = "Exports"
        const val CURRENT_VERSION = 2
    }

    private val timestampFmt: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")

    fun newBackupFileName(now: LocalDateTime = LocalDateTime.now()): String =
        "JILN_Backup_${now.format(timestampFmt)}.json"

    fun buildJson(
        payload: BackupPayload,
        settings: AppSettings? = null
    ): String {
        val root = JSONObject()
        root.put("app", "JILNAttendance")
        root.put("version", CURRENT_VERSION)
        root.put("exportedAt", System.currentTimeMillis())
        root.put("exportedAtIso", Instant.now().toString())
        payload.syncEpoch?.let { root.put("syncEpoch", it) }

        val locationArray = JSONArray()
        for (loc in payload.locations) {
            val obj = JSONObject()
            obj.put("uuid", loc.uuid)
            obj.put("name", loc.name)
            obj.put("isMainChurch", loc.isMainChurch)
            obj.put("sortOrder", loc.sortOrder)
            obj.put("createdAt", loc.createdAt)
            obj.put("updatedAt", loc.updatedAt)
            obj.put("updatedByDevice", loc.updatedByDevice)
            obj.put("versionVector", vectorJson(loc.versionMap))
            loc.deletedAt?.let { obj.put("deletedAt", it) } ?: obj.put("deletedAt", JSONObject.NULL)
            locationArray.put(obj)
        }
        root.put("locations", locationArray)

        val typeArray = JSONArray()
        for (type in payload.gatheringTypes) {
            val obj = JSONObject()
            obj.put("uuid", type.uuid)
            obj.put("name", type.name)
            obj.put("isSundayService", type.isSundayService)
            obj.put("sortOrder", type.sortOrder)
            obj.put("createdAt", type.createdAt)
            obj.put("updatedAt", type.updatedAt)
            obj.put("updatedByDevice", type.updatedByDevice)
            obj.put("versionVector", vectorJson(type.versionMap))
            type.deletedAt?.let { obj.put("deletedAt", it) } ?: obj.put("deletedAt", JSONObject.NULL)
            typeArray.put(obj)
        }
        root.put("gatheringTypes", typeArray)

        val peopleArray = JSONArray()
        for (p in payload.people) {
            val obj = JSONObject()
            obj.put("uuid", p.uuid)
            obj.put("name", p.name)
            obj.put("phone", p.phone)
            obj.put("birthdate", p.birthdateEpochDay?.let { LocalDate.ofEpochDay(it).toString() } ?: JSONObject.NULL)
            obj.put("manualAge", p.manualAge ?: JSONObject.NULL)
            obj.put("gender", p.gender ?: JSONObject.NULL)
            obj.put("profile", p.profile)
            obj.put("secondaryProfile", p.secondaryProfileEnum?.code ?: JSONObject.NULL)
            obj.put("status", p.statusEnum.name)
            obj.put("homeLocationUuid", p.homeLocationUuid ?: JSONObject.NULL)
            obj.put("notes", p.notes)
            obj.put("isArchived", p.isArchived)
            obj.put("createdAt", p.createdAt)
            obj.put("updatedAt", p.updatedAt)
            obj.put("updatedByDevice", p.updatedByDevice)
            obj.put("versionVector", vectorJson(p.versionMap))
            p.deletedAt?.let { obj.put("deletedAt", it) } ?: obj.put("deletedAt", JSONObject.NULL)
            p.mergedIntoUuid?.let { obj.put("mergedIntoUuid", it) } ?: obj.put("mergedIntoUuid", JSONObject.NULL)
            obj.put("archivedAt", p.archivedAt ?: JSONObject.NULL)
            peopleArray.put(obj)
        }
        root.put("people", peopleArray)

        val tokenArray = JSONArray()
        for (t in payload.qrTokens) {
            val obj = JSONObject()
            obj.put("token", t.token)
            obj.put("personUuid", t.personUuid)
            obj.put("isPrimary", t.isPrimary)
            obj.put("createdAt", t.createdAt)
            obj.put("updatedAt", t.updatedAt)
            obj.put("updatedByDevice", t.updatedByDevice)
            obj.put("versionVector", vectorJson(t.versionMap))
            t.deletedAt?.let { obj.put("deletedAt", it) } ?: obj.put("deletedAt", JSONObject.NULL)
            tokenArray.put(obj)
        }
        root.put("qrTokens", tokenArray)

        val gatheringArray = JSONArray()
        for (g in payload.gatherings) {
            val obj = JSONObject()
            obj.put("uuid", g.uuid)
            obj.put("typeUuid", g.typeUuid)
            obj.put("locationUuid", g.locationUuid)
            obj.put("date", LocalDate.ofEpochDay(g.dateEpochDay).toString())
            obj.put("timeMinutes", g.timeMinutes ?: JSONObject.NULL)
            obj.put("title", g.title)
            obj.put("notes", g.notes)
            obj.put("createdAt", g.createdAt)
            obj.put("updatedAt", g.updatedAt)
            obj.put("updatedByDevice", g.updatedByDevice)
            obj.put("versionVector", vectorJson(g.versionMap))
            g.deletedAt?.let { obj.put("deletedAt", it) } ?: obj.put("deletedAt", JSONObject.NULL)
            gatheringArray.put(obj)
        }
        root.put("gatherings", gatheringArray)

        val attendanceArray = JSONArray()
        for (a in payload.attendance) {
            val obj = JSONObject()
            obj.put("uuid", a.uuid)
            obj.put("personUuid", a.personUuid)
            obj.put("gatheringUuid", a.gatheringUuid)
            obj.put("role", a.roleEnum.name)
            obj.put("createdAt", a.createdAt)
            obj.put("updatedAt", a.updatedAt)
            obj.put("updatedByDevice", a.updatedByDevice)
            obj.put("versionVector", vectorJson(a.versionMap))
            a.deletedAt?.let { obj.put("deletedAt", it) } ?: obj.put("deletedAt", JSONObject.NULL)
            attendanceArray.put(obj)
        }
        root.put("attendance", attendanceArray)

        if (settings != null) {
            val settingsObj = JSONObject()
            settingsObj.put("themeMode", settings.themeMode.name)
            settingsObj.put("accent", settings.accent.name)
            settingsObj.put("textSize", settings.textSize.name)
            settingsObj.put("uiSize", settings.uiSize.name)
            settingsObj.put("tabLabelMode", settings.tabLabelMode.name)
            settingsObj.put("autoBackup", settings.autoBackup)
            settingsObj.put("autoBackupFrequency", settings.autoBackupFrequency.name)
            settingsObj.put("keepBackups", settings.keepBackups)
            root.put("settings", settingsObj)
        }

        return root.toString(2)
    }

    fun writeBackupToTree(
        treeUriString: String,
        payload: BackupPayload,
        keep: Int = 20,
        settings: AppSettings? = null
    ): String {
        val tree = FolderAccess.tree(context, treeUriString)
            ?: throw BackupException("Backup folder is no longer available. Please choose the folder again in Settings.")
        val backupsDir = FolderAccess.childDirectory(context, tree, BACKUPS_DIR)
        val name = newBackupFileName()
        val uri = FolderAccess.createOrReplaceFile(
            context, backupsDir, "application/json", name
        )
        FolderAccess.writeText(context, uri, buildJson(payload, settings))
        FolderAccess.pruneOldBackups(context, backupsDir, keep = keep)
        return name
    }

    fun parseBackup(text: String): BackupPayload {
        val root = try {
            JSONObject(text)
        } catch (e: Exception) {
            throw BackupException("This file does not look like a JILN Attendance backup.")
        }
        val app = root.optString("app", "")
        if (app.isNotBlank() && app != "JILNAttendance") {
            throw BackupException("This file was not created by JILN Attendance.")
        }
        val version = root.optInt("version", 1)
        if (version > CURRENT_VERSION) {
            throw BackupException("This backup was made by a newer version of the app. Please update the app first.")
        }
        val settings = parseSettings(root)
        return if (version >= 2) parseV2(root, settings) else parseV1(root, settings)
    }

    private fun parseSettings(root: JSONObject): BackupSettings? {
        if (!root.has("settings") || root.isNull("settings")) return null
        val obj = root.optJSONObject("settings") ?: return null
        fun enumName(key: String): String? =
            if (obj.has(key) && !obj.isNull(key)) obj.optString(key).ifBlank { null } else null
        return BackupSettings(
            themeMode = enumName("themeMode")?.let { ThemeMode.fromName(it) },
            accent = enumName("accent")?.let { AccentTheme.fromName(it) },
            textSize = enumName("textSize")?.let { TextSizeOption.fromName(it) },
            uiSize = enumName("uiSize")?.let { UiSizeOption.fromName(it) },
            tabLabelMode = enumName("tabLabelMode")?.let { TabLabelMode.fromName(it) },
            autoBackup = if (obj.has("autoBackup")) obj.optBoolean("autoBackup") else null,
            autoBackupFrequency = enumName("autoBackupFrequency")?.let { BackupFrequency.fromName(it) },
            keepBackups = if (obj.has("keepBackups")) obj.optInt("keepBackups").takeIf { it > 0 } else null
        )
    }

    private fun parseV2(root: JSONObject, settings: BackupSettings?): BackupPayload {
        val now = System.currentTimeMillis()
        val locations = mutableListOf<Location>()
        val locArray = root.optJSONArray("locations") ?: JSONArray()
        for (i in 0 until locArray.length()) {
            val obj = locArray.optJSONObject(i) ?: continue
            val uuid = obj.optString("uuid").trim()
            if (uuid.isEmpty()) continue
            locations += Location(
                uuid = uuid,
                name = obj.optString("name").trim().ifBlank { "Location" },
                isMainChurch = obj.optBoolean("isMainChurch", false),
                sortOrder = obj.optInt("sortOrder", 0),
                createdAt = obj.optLong("createdAt", now),
                updatedAt = obj.optLong("updatedAt", now),
                updatedByDevice = obj.optString("updatedByDevice", LEGACY_DEVICE_ID),
                versionVector = VersionVector.encode(parseVector(obj)),
                deletedAt = optLongOrNull(obj, "deletedAt")
            )
        }
        if (locations.none { it.uuid == SyncIds.mainChurchUuid }) {
            locations += Location.mainChurch(now)
        }

        val types = mutableListOf<GatheringType>()
        val typeArray = root.optJSONArray("gatheringTypes") ?: JSONArray()
        for (i in 0 until typeArray.length()) {
            val obj = typeArray.optJSONObject(i) ?: continue
            val uuid = obj.optString("uuid").trim()
            if (uuid.isEmpty()) continue
            types += GatheringType(
                uuid = uuid,
                name = obj.optString("name").trim().ifBlank { "Other" },
                isSundayService = obj.optBoolean("isSundayService", false),
                sortOrder = obj.optInt("sortOrder", 0),
                createdAt = obj.optLong("createdAt", now),
                updatedAt = obj.optLong("updatedAt", now),
                updatedByDevice = obj.optString("updatedByDevice", LEGACY_DEVICE_ID),
                versionVector = VersionVector.encode(parseVector(obj)),
                deletedAt = optLongOrNull(obj, "deletedAt")
            )
        }
        if (types.none { it.uuid == SyncIds.sundayServiceTypeUuid }) {
            types += GatheringType.defaults(now)
        }

        val people = mutableListOf<Person>()
        val peopleArray = root.optJSONArray("people") ?: JSONArray()
        for (i in 0 until peopleArray.length()) {
            val obj = peopleArray.optJSONObject(i) ?: continue
            val uuid = obj.optString("uuid").trim()
            val name = obj.optString("name").trim()
            if (uuid.isEmpty() || name.isEmpty()) continue
            val birthdateStr = if (obj.isNull("birthdate")) null else obj.optString("birthdate").ifBlank { null }
            people += Person(
                uuid = uuid,
                name = name,
                phone = obj.optString("phone", ""),
                birthdateEpochDay = birthdateStr?.let { runCatching { LocalDate.parse(it).toEpochDay() }.getOrNull() },
                manualAge = if (obj.isNull("manualAge")) null else obj.optInt("manualAge").takeIf { it > 0 },
                gender = obj.optString("gender").ifBlank { null },
                profile = Profile.fromCode(obj.optString("profile", "FT")).code,
                secondaryProfile = if (obj.isNull("secondaryProfile")) null else obj.optString("secondaryProfile").ifBlank { null },
                status = PersonStatus.fromName(obj.optString("status", "MEMBER").ifBlank { null }).name,
                homeLocationUuid = if (obj.isNull("homeLocationUuid")) null else obj.optString("homeLocationUuid").ifBlank { null },
                notes = obj.optString("notes", ""),
                isArchived = obj.optBoolean("isArchived", false),
                archivedAt = optLongOrNull(obj, "archivedAt"),
                createdAt = obj.optLong("createdAt", now),
                updatedAt = obj.optLong("updatedAt", now),
                updatedByDevice = obj.optString("updatedByDevice", LEGACY_DEVICE_ID),
                versionVector = VersionVector.encode(parseVector(obj)),
                deletedAt = optLongOrNull(obj, "deletedAt"),
                mergedIntoUuid = if (obj.isNull("mergedIntoUuid")) null else obj.optString("mergedIntoUuid").ifBlank { null }
            )
        }

        val tokens = mutableListOf<PersonQrToken>()
        val tokenArray = root.optJSONArray("qrTokens") ?: JSONArray()
        for (i in 0 until tokenArray.length()) {
            val obj = tokenArray.optJSONObject(i) ?: continue
            val token = QrTokens.validTokenOrNull(obj.optString("token")) ?: continue
            val personUuid = obj.optString("personUuid").trim()
            if (personUuid.isEmpty()) continue
            tokens += PersonQrToken(
                token = token,
                personUuid = personUuid,
                isPrimary = obj.optBoolean("isPrimary", false),
                createdAt = obj.optLong("createdAt", now),
                updatedAt = obj.optLong("updatedAt", now),
                updatedByDevice = obj.optString("updatedByDevice", LEGACY_DEVICE_ID),
                versionVector = VersionVector.encode(parseVector(obj)),
                deletedAt = optLongOrNull(obj, "deletedAt")
            )
        }

        val gatherings = mutableListOf<Gathering>()
        val gatheringArray = root.optJSONArray("gatherings") ?: JSONArray()
        for (i in 0 until gatheringArray.length()) {
            val obj = gatheringArray.optJSONObject(i) ?: continue
            val uuid = obj.optString("uuid").trim()
            if (uuid.isEmpty()) continue
            val dateStr = obj.optString("date")
            val epochDay = runCatching { LocalDate.parse(dateStr).toEpochDay() }.getOrNull() ?: continue
            gatherings += Gathering(
                uuid = uuid,
                typeUuid = obj.optString("typeUuid", SyncIds.sundayServiceTypeUuid),
                locationUuid = obj.optString("locationUuid", SyncIds.mainChurchUuid),
                dateEpochDay = epochDay,
                timeMinutes = if (obj.isNull("timeMinutes")) null else obj.optInt("timeMinutes"),
                title = obj.optString("title", "Sunday Service").trim().ifBlank { "Sunday Service" },
                notes = obj.optString("notes", ""),
                createdAt = obj.optLong("createdAt", now),
                updatedAt = obj.optLong("updatedAt", now),
                updatedByDevice = obj.optString("updatedByDevice", LEGACY_DEVICE_ID),
                versionVector = VersionVector.encode(parseVector(obj)),
                deletedAt = optLongOrNull(obj, "deletedAt")
            )
        }

        val attendance = mutableListOf<AttendanceRecord>()
        val attArray = root.optJSONArray("attendance") ?: JSONArray()
        for (i in 0 until attArray.length()) {
            val obj = attArray.optJSONObject(i) ?: continue
            val uuid = obj.optString("uuid").trim()
            val personUuid = obj.optString("personUuid").trim()
            val gatheringUuid = obj.optString("gatheringUuid").trim()
            if (uuid.isEmpty() || personUuid.isEmpty() || gatheringUuid.isEmpty()) continue
            attendance += AttendanceRecord(
                uuid = uuid,
                personUuid = personUuid,
                gatheringUuid = gatheringUuid,
                role = AttendanceRole.fromName(obj.optString("role", "ATTENDEE")).name,
                createdAt = obj.optLong("createdAt", now),
                updatedAt = obj.optLong("updatedAt", now),
                updatedByDevice = obj.optString("updatedByDevice", LEGACY_DEVICE_ID),
                versionVector = VersionVector.encode(parseVector(obj)),
                deletedAt = optLongOrNull(obj, "deletedAt")
            )
        }

        return BackupPayload(
            version = 2,
            locations = locations,
            gatheringTypes = types,
            people = people,
            qrTokens = tokens,
            gatherings = gatherings,
            attendance = attendance,
            syncEpoch = root.optString("syncEpoch").ifBlank { null },
            settings = settings
        )
    }

    /** Converts a v1 members/attendance file into the v3 payload in memory. */
    private fun parseV1(root: JSONObject, settings: BackupSettings?): BackupPayload {
        val now = System.currentTimeMillis()
        val membersArray = root.optJSONArray("members")
            ?: throw BackupException("Backup file is missing member data.")
        val attendanceArray = root.optJSONArray("attendance") ?: JSONArray()

        val people = mutableListOf<Person>()
        val tokens = mutableListOf<PersonQrToken>()
        val personUuidByOldId = mutableMapOf<Long, String>()
        val vv = VersionVector.encode(mapOf(LEGACY_DEVICE_ID to 1L))

        for (i in 0 until membersArray.length()) {
            val obj = membersArray.optJSONObject(i) ?: continue
            val name = obj.optString("name").trim()
            if (name.isEmpty()) continue
            val oldId = obj.optLong("id", 0L)
            val uuid = obj.optString("uuid").trim().ifBlank { SyncIds.newUuid() }
            if (oldId != 0L) personUuidByOldId[oldId] = uuid
            val birthdateStr = if (obj.isNull("birthdate")) null else obj.optString("birthdate").ifBlank { null }
            val birthdate = birthdateStr?.let { runCatching { LocalDate.parse(it).toEpochDay() }.getOrNull() }
            val createdAt = obj.optLong("createdAt", now)
            val updatedAt = obj.optLong("updatedAt", now)
            people += Person(
                uuid = uuid,
                name = name,
                phone = obj.optString("phone", ""),
                birthdateEpochDay = birthdate,
                manualAge = if (obj.isNull("manualAge")) null else obj.optInt("manualAge").takeIf { it > 0 },
                gender = obj.optString("gender").ifBlank { null },
                profile = Profile.fromCode(obj.optString("profile", "FT")).code,
                secondaryProfile = if (obj.isNull("secondaryProfile")) null else obj.optString("secondaryProfile").ifBlank { null },
                status = PersonStatus.MEMBER.name,
                homeLocationUuid = SyncIds.mainChurchUuid,
                notes = obj.optString("notes", ""),
                isArchived = obj.optBoolean("isArchived", false),
                archivedAt = optLongOrNull(obj, "archivedAt"),
                createdAt = createdAt,
                updatedAt = updatedAt,
                updatedByDevice = LEGACY_DEVICE_ID,
                versionVector = vv
            )
            val token = if (obj.isNull("qrToken")) null else QrTokens.validTokenOrNull(obj.optString("qrToken"))
            if (token != null) {
                tokens += PersonQrToken(
                    token = token,
                    personUuid = uuid,
                    isPrimary = true,
                    createdAt = createdAt,
                    updatedAt = updatedAt,
                    updatedByDevice = LEGACY_DEVICE_ID,
                    versionVector = vv
                )
            }
        }

        val gatheringsByDate = mutableMapOf<Long, Gathering>()
        val attendance = mutableListOf<AttendanceRecord>()
        val seen = mutableSetOf<Pair<String, Long>>()
        for (i in 0 until attendanceArray.length()) {
            val obj = attendanceArray.optJSONObject(i) ?: continue
            val memberId = obj.optLong("memberId", -1L)
            val personUuid = personUuidByOldId[memberId] ?: continue
            val dateStr = obj.optString("date")
            val epochDay = runCatching { LocalDate.parse(dateStr).toEpochDay() }.getOrNull() ?: continue
            if (!seen.add(personUuid to epochDay)) continue
            val gathering = gatheringsByDate.getOrPut(epochDay) {
                Gathering.mainSundayService(epochDay, now)
            }
            attendance += AttendanceRecord(
                uuid = SyncIds.attendanceUuid(personUuid, gathering.uuid),
                personUuid = personUuid,
                gatheringUuid = gathering.uuid,
                role = AttendanceRole.ATTENDEE.name,
                createdAt = now,
                updatedAt = now,
                updatedByDevice = LEGACY_DEVICE_ID,
                versionVector = vv
            )
        }

        return BackupPayload(
            version = 1,
            locations = listOf(
                Location.mainChurch(now),
                defaultExtension(SyncIds.topasSogodUuid, "Topas Sogod", 1, now),
                defaultExtension(SyncIds.stoDomingoUuid, "Sto. Domingo", 2, now),
                defaultExtension(SyncIds.dolorosaUuid, "Dolorosa", 3, now)
            ),
            gatheringTypes = GatheringType.defaults(now),
            people = people,
            qrTokens = tokens,
            gatherings = gatheringsByDate.values.toList(),
            attendance = attendance,
            syncEpoch = null,
            settings = settings
        )
    }

    private fun defaultExtension(uuid: String, name: String, order: Int, now: Long): Location =
        Location(
            uuid = uuid, name = name, isMainChurch = false, sortOrder = order,
            createdAt = now, updatedAt = now,
            versionVector = VersionVector.encode(mapOf(LEGACY_DEVICE_ID to 1L))
        )

    fun summarize(text: String): BackupSummary {
        val root = JSONObject(text)
        val version = root.optInt("version", 1)
        if (version >= 2) {
            val peopleArray = root.optJSONArray("people") ?: JSONArray()
            val attArray = root.optJSONArray("attendance") ?: JSONArray()
            var archived = 0
            for (i in 0 until peopleArray.length()) {
                if (peopleArray.optJSONObject(i)?.optBoolean("isArchived", false) == true) archived++
            }
            return BackupSummary(
                memberCount = peopleArray.length(),
                archivedCount = archived,
                attendanceCount = attArray.length(),
                exportedAtMillis = root.optLong("exportedAt", 0L),
                version = version
            )
        }
        val membersArray = root.optJSONArray("members") ?: JSONArray()
        val attendanceArray = root.optJSONArray("attendance") ?: JSONArray()
        var archived = 0
        for (i in 0 until membersArray.length()) {
            if (membersArray.optJSONObject(i)?.optBoolean("isArchived", false) == true) archived++
        }
        return BackupSummary(
            memberCount = membersArray.length(),
            archivedCount = archived,
            attendanceCount = attendanceArray.length(),
            exportedAtMillis = root.optLong("exportedAt", 0L),
            version = version
        )
    }

    fun readBackupFile(uri: Uri): String = FolderAccess.readText(context, uri)

    private fun vectorJson(vector: Map<String, Long>): JSONObject {
        val obj = JSONObject()
        for ((key, value) in vector.toSortedMap()) obj.put(key, value)
        return obj
    }

    private fun parseVector(obj: JSONObject): Map<String, Long> {
        val raw = obj.optJSONObject("versionVector") ?: return emptyMap()
        val result = mutableMapOf<String, Long>()
        val keys = raw.keys()
        while (keys.hasNext()) {
            val key = keys.next()
            val value = raw.optLong(key, 0L)
            if (value > 0L) result[key] = value
        }
        return result
    }

    private fun optLongOrNull(obj: JSONObject, key: String): Long? {
        if (!obj.has(key) || obj.isNull(key)) return null
        val value = obj.optLong(key, 0L)
        return value.takeIf { it != 0L }
    }
}
