package ph.jiln.attendance.data

import android.content.Context
import android.net.Uri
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

/** Full backup/restore payload (v2 file format; v1 files convert in). */
data class BackupPayload(
    val version: Int,
    val locations: List<Location>,
    val gatheringTypes: List<GatheringType>,
    val people: List<Person>,
    val qrTokens: List<PersonQrToken>,
    val gatherings: List<Gathering>,
    val attendance: List<AttendanceRecord>,
    val settings: BackupSettings? = null,
    /** Verified file checksum (sha256:...), or null for older backups without one. */
    val checksum: String? = null,
    /** Care Queue tasks (schema v6). Older backups simply have none. */
    val followUpTasks: List<FollowUpTask> = emptyList(),
    /** Contact log entries (schema v6). Older backups simply have none. */
    val contactLogs: List<ContactLog> = emptyList()
) {
    /**
     * True when this snapshot carries actual church data (members,
     * gatherings, attendance or their QR tokens). Locations and gathering
     * types alone do not count: they exist from setup/seeding before any
     * real data. Automatic backups skip empty snapshots so a folder-choice
     * or safety backup taken right after setup/clear-data cannot later be
     * mistaken for a real backup (restoring it shows the location but
     * zero members).
     */
    fun hasAnyData(): Boolean =
        people.isNotEmpty() || gatherings.isNotEmpty() ||
            attendance.isNotEmpty() || qrTokens.isNotEmpty()
}

class BackupException(message: String) : Exception(message)

/**
 * Human-readable JSON backups stored in the folder the user picked.
 * The JSON format itself lives in [BackupJson] (pure, unit-tested);
 * this class only adds the Android file IO.
 */
class BackupManager(private val context: Context) {

    companion object {
        const val BACKUPS_DIR = "Backups"
        const val EXPORTS_DIR = "Exports"
        /** Report packets live in Exports/Packets (one PDF per packet). */
        const val PACKETS_DIR = "Packets"
        const val CURRENT_VERSION = BackupJson.CURRENT_VERSION
    }

    private val timestampFmt: DateTimeFormatter =
        DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")

    fun newBackupFileName(now: LocalDateTime = LocalDateTime.now()): String =
        "JILN_Backup_${now.format(timestampFmt)}.json"

    fun buildJson(
        payload: BackupPayload,
        settings: AppSettings? = null
    ): String = BackupJson.build(payload, settings)

    fun writeBackupToTree(
        treeUriString: String,
        payload: BackupPayload,
        keep: Int = 20,
        settings: AppSettings? = null,
        password: String? = null,
        protectNames: Set<String> = emptySet()
    ): String {
        val tree = FolderAccess.tree(context, treeUriString)
            ?: throw BackupException("Backup folder is no longer available. Please choose the folder again in Settings.")
        val backupsDir = FolderAccess.childDirectory(context, tree, BACKUPS_DIR)
        val name = newBackupFileName()
        val uri = FolderAccess.createOrReplaceFile(
            context, backupsDir, "application/json", name
        )
        val json = buildJson(payload, settings)
        val text = if (!password.isNullOrEmpty()) BackupCrypto.encrypt(json, password) else json
        FolderAccess.writeText(context, uri, text)
        // The file just written (and any file being restored right now) is
        // protected from retention so it can never be pruned in the same step.
        FolderAccess.pruneOldBackups(context, backupsDir, keep = keep, protectNames = protectNames + name)
        return name
    }

    fun parseBackup(text: String): BackupPayload = BackupJson.parse(text)

    fun summarize(text: String): BackupSummary = BackupJson.summarize(text)

    fun readBackupFile(uri: Uri): String = FolderAccess.readText(context, uri)
}
