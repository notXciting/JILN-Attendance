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
    val exportedAtMillis: Long
)

class BackupException(message: String) : Exception(message)

/**
 * Human-readable JSON backups stored in the folder the user picked.
 * Format (version 1):
 * { "app": "JILNAttendance", "version": 1, "exportedAt": <epochMillis>,
 *   "members": [ {...} ], "attendance": [ {"memberId":1,"date":"2026-12-13"} ] }
 */
class BackupManager(private val context: Context) {

    companion object {
        const val BACKUPS_DIR = "Backups"
        const val EXPORTS_DIR = "Exports"
    }

    private val timestampFmt: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")

    fun newBackupFileName(now: LocalDateTime = LocalDateTime.now()): String =
        "JILN_Backup_${now.format(timestampFmt)}.json"

    fun buildJson(members: List<Member>, attendance: List<AttendanceRecord>): String {
        val root = JSONObject()
        root.put("app", "JILNAttendance")
        root.put("version", 1)
        root.put("exportedAt", System.currentTimeMillis())
        root.put(
            "exportedAtIso",
            Instant.now().toString()
        )

        val memberArray = JSONArray()
        for (m in members) {
            val obj = JSONObject()
            obj.put("id", m.id)
            obj.put("name", m.name)
            obj.put("phone", m.phone)
            obj.put(
                "birthdate",
                m.birthdateEpochDay?.let { LocalDate.ofEpochDay(it).toString() }
                    ?: JSONObject.NULL
            )
            obj.put("manualAge", m.manualAge ?: JSONObject.NULL)
            obj.put("gender", m.gender ?: JSONObject.NULL)
            obj.put("profile", m.profile)
            obj.put("notes", m.notes)
            obj.put("isArchived", m.isArchived)
            obj.put("createdAt", m.createdAt)
            obj.put("updatedAt", m.updatedAt)
            obj.put("archivedAt", m.archivedAt ?: JSONObject.NULL)
            memberArray.put(obj)
        }
        root.put("members", memberArray)

        val attendanceArray = JSONArray()
        for (a in attendance) {
            val obj = JSONObject()
            obj.put("memberId", a.memberId)
            obj.put("date", LocalDate.ofEpochDay(a.dateEpochDay).toString())
            attendanceArray.put(obj)
        }
        root.put("attendance", attendanceArray)

        return root.toString(2)
    }

    /**
     * Writes a backup of the given snapshot into the Backups/ subfolder of
     * the chosen folder (created on first use), then prunes older backups
     * in that subfolder down to [keep].
     * Returns the file name written.
     */
    fun writeBackupToTree(
        treeUriString: String,
        members: List<Member>,
        attendance: List<AttendanceRecord>,
        keep: Int = 20
    ): String {
        val tree = FolderAccess.tree(context, treeUriString)
            ?: throw BackupException("Backup folder is no longer available. Please choose the folder again in Settings.")
        val backupsDir = FolderAccess.childDirectory(context, tree, BACKUPS_DIR)
        val name = newBackupFileName()
        val uri = FolderAccess.createOrReplaceFile(
            context, backupsDir, "application/json", name
        )
        FolderAccess.writeText(context, uri, buildJson(members, attendance))
        FolderAccess.pruneOldBackups(context, backupsDir, keep = keep)
        return name
    }

    fun parseBackup(text: String): Pair<List<Member>, List<AttendanceRecord>> {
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
        if (version > 1) {
            throw BackupException("This backup was made by a newer version of the app. Please update the app first.")
        }
        val membersArray = root.optJSONArray("members")
            ?: throw BackupException("Backup file is missing member data.")
        val attendanceArray = root.optJSONArray("attendance") ?: JSONArray()

        val members = mutableListOf<Member>()
        for (i in 0 until membersArray.length()) {
            val obj = membersArray.optJSONObject(i) ?: continue
            val name = obj.optString("name").trim()
            if (name.isEmpty()) continue
            val birthdateStr = if (obj.isNull("birthdate")) null else obj.optString("birthdate").ifBlank { null }
            val birthdate = birthdateStr?.let {
                runCatching { LocalDate.parse(it).toEpochDay() }.getOrNull()
            }
            members += Member(
                id = obj.optLong("id", 0L),
                name = name,
                phone = obj.optString("phone", ""),
                birthdateEpochDay = birthdate,
                manualAge = if (obj.isNull("manualAge")) null else obj.optInt("manualAge").takeIf { it > 0 },
                gender = obj.optString("gender").ifBlank { null },
                profile = Profile.fromCode(obj.optString("profile", "FT")).code,
                notes = obj.optString("notes", ""),
                isArchived = obj.optBoolean("isArchived", false),
                createdAt = obj.optLong("createdAt", System.currentTimeMillis()),
                updatedAt = obj.optLong("updatedAt", System.currentTimeMillis()),
                archivedAt = if (obj.isNull("archivedAt")) null else obj.optLong("archivedAt")
            )
        }

        val validIds = members.map { it.id }.toSet()
        val records = mutableListOf<AttendanceRecord>()
        val seen = mutableSetOf<Pair<Long, Long>>()
        for (i in 0 until attendanceArray.length()) {
            val obj = attendanceArray.optJSONObject(i) ?: continue
            val memberId = obj.optLong("memberId", -1L)
            if (memberId !in validIds) continue
            val dateStr = obj.optString("date")
            val epochDay = runCatching { LocalDate.parse(dateStr).toEpochDay() }.getOrNull() ?: continue
            val key = memberId to epochDay
            if (seen.add(key)) {
                records += AttendanceRecord(memberId = memberId, dateEpochDay = epochDay)
            }
        }
        return members to records
    }

    fun summarize(text: String): BackupSummary {
        val root = JSONObject(text)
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
            exportedAtMillis = root.optLong("exportedAt", 0L)
        )
    }

    fun readBackupFile(uri: Uri): String = FolderAccess.readText(context, uri)
}
