package ph.jiln.attendance.data

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ph.jiln.attendance.export.AttendanceSheetBuilder
import ph.jiln.attendance.export.DocxWriter
import java.time.YearMonth
import java.util.concurrent.atomic.AtomicBoolean

class AppRepository(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val database: JilnDatabase = Room.databaseBuilder(
        context.applicationContext,
        JilnDatabase::class.java,
        "jiln_attendance.db"
    ).build()

    val settingsRepository = SettingsRepository(context)
    val backupManager = BackupManager(context)

    private val dirty = AtomicBoolean(false)
    private var backupJob: Job? = null

    val settings: Flow<AppSettings> = settingsRepository.settings
    val members: Flow<List<Member>> = database.memberDao().observeAll()
    val attendance: Flow<List<AttendanceRecord>> = database.attendanceDao().observeAll()

    // ---------- Members ----------

    suspend fun addMember(member: Member): Long {
        val id = database.memberDao().insert(member)
        markDirtyAndScheduleBackup()
        return id
    }

    suspend fun updateMember(member: Member) {
        database.memberDao().update(member.copy(updatedAt = System.currentTimeMillis()))
        markDirtyAndScheduleBackup()
    }

    suspend fun setArchived(id: Long, archived: Boolean) {
        val now = System.currentTimeMillis()
        database.memberDao().setArchived(id, archived, if (archived) now else null, now)
        markDirtyAndScheduleBackup()
    }

    suspend fun deleteMember(id: Long) {
        database.memberDao().deleteById(id)
        markDirtyAndScheduleBackup()
    }

    suspend fun getMember(id: Long): Member? = database.memberDao().getById(id)

    suspend fun findDuplicate(name: String, excludeId: Long): Member? =
        database.memberDao().findDuplicate(name.trim(), excludeId)

    // ---------- Attendance ----------

    suspend fun setPresent(memberId: Long, dateEpochDay: Long, present: Boolean) {
        if (present) {
            database.attendanceDao().insert(
                AttendanceRecord(memberId = memberId, dateEpochDay = dateEpochDay)
            )
        } else {
            database.attendanceDao().delete(memberId, dateEpochDay)
        }
        markDirtyAndScheduleBackup()
    }

    suspend fun markAllPresent(memberIds: List<Long>, dateEpochDay: Long) {
        val records = memberIds.map { AttendanceRecord(memberId = it, dateEpochDay = dateEpochDay) }
        database.attendanceDao().insertAll(records)
        markDirtyAndScheduleBackup()
    }

    suspend fun clearDate(dateEpochDay: Long) {
        database.attendanceDao().deleteByDate(dateEpochDay)
        markDirtyAndScheduleBackup()
    }

    // ---------- Backup ----------

    private fun markDirtyAndScheduleBackup() {
        dirty.set(true)
        scheduleAutoBackup()
    }

    private fun scheduleAutoBackup() {
        backupJob?.cancel()
        backupJob = scope.launch {
            delay(3_000)
            runAutoBackup()
        }
    }

    private suspend fun runAutoBackup() {
        val current = settingsRepository.settings.first()
        if (!current.autoBackup || !current.hasFolder) return
        val due = BackupSchedule.shouldBackup(
            current.autoBackupFrequency, current.lastBackupAt,
            System.currentTimeMillis(), dirty.get()
        )
        if (!due) return
        runCatching { writeBackupNow() }
    }

    /**
     * Called when the app opens. For Daily/Weekly frequencies this takes
     * the scheduled backup if one is due (first open of the day/week),
     * without needing any background service.
     */
    suspend fun checkScheduledBackup() {
        runAutoBackup()
    }

    /** Deletes older backups in Backups/ beyond the configured retention. */
    suspend fun pruneToRetention() {
        val current = settingsRepository.settings.first()
        val folderUri = current.folderUriString ?: return
        val tree = FolderAccess.tree(context, folderUri) ?: return
        val backupsDir = FolderAccess.childDirectory(context, tree, BackupManager.BACKUPS_DIR)
        FolderAccess.pruneOldBackups(context, backupsDir, keep = current.keepBackups)
    }

    /** Immediate backup. Returns the file name written. */
    suspend fun writeBackupNow(): String {
        val current = settingsRepository.settings.first()
        val folderUri = current.folderUriString
            ?: throw BackupException("No backup folder selected yet. Choose a folder in Settings.")
        val membersOnce = database.memberDao().getAllOnce()
        val attendanceOnce = database.attendanceDao().getAllOnce()
        val fileName = backupManager.writeBackupToTree(
            folderUri, membersOnce, attendanceOnce, keep = current.keepBackups
        )
        dirty.set(false)
        settingsRepository.recordBackup(System.currentTimeMillis(), fileName)
        return fileName
    }

    fun backupsInFolderBlocking(folderUriString: String): List<BackupFileInfo> {
        val tree = FolderAccess.tree(context, folderUriString) ?: return emptyList()
        // New backups live in Backups/; the root listing keeps backups made
        // by older versions (written directly in the chosen folder) visible.
        val backupsDir = FolderAccess.childDirectory(context, tree, BackupManager.BACKUPS_DIR)
        val fromBackups = FolderAccess.listBackups(context, backupsDir)
        val fromRoot = if (backupsDir.uri == tree.uri) emptyList()
            else FolderAccess.listBackups(context, tree)
        return (fromBackups + fromRoot)
            .distinctBy { it.uri }
            .sortedByDescending { it.lastModified }
    }

    fun flushBackupOnStop() {
        if (!dirty.get()) return
        scope.launch { runAutoBackup() }
    }

    // ---------- Restore ----------

    suspend fun readBackupText(uri: Uri): String = backupManager.readBackupFile(uri)

    suspend fun summarizeBackup(uri: Uri): BackupSummary {
        val text = backupManager.readBackupFile(uri)
        return backupManager.summarize(text)
    }

    /**
     * Replaces all current data with the backup contents. A safety backup of
     * the current data is written first when a folder is available.
     */
    suspend fun restoreFromUri(uri: Uri) {
        val text = backupManager.readBackupFile(uri)
        val (members, records) = backupManager.parseBackup(text)

        runCatching {
            if (settingsRepository.settings.first().hasFolder) {
                writeBackupNow()
            }
        }

        database.withTransaction {
            database.attendanceDao().deleteAll()
            database.memberDao().deleteAll()
            database.memberDao().insertAll(members)
            database.attendanceDao().insertAll(records)
        }
        dirty.set(true)
        scheduleAutoBackup()
    }

    // ---------- Export ----------

    suspend fun exportMonthDocx(yearMonth: YearMonth): String {
        val current = settingsRepository.settings.first()
        val folderUri = current.folderUriString
            ?: throw BackupException("No export folder selected yet. Choose a folder in Settings.")
        val tree = FolderAccess.tree(context, folderUri)
            ?: throw BackupException("The selected folder is no longer available. Please choose it again in Settings.")

        val membersOnce = database.memberDao().getAllOnce()
        val attendanceOnce = database.attendanceDao().getAllOnce()
        val rows = AttendanceSheetBuilder.buildRows(membersOnce, attendanceOnce, yearMonth)
        val pages = AttendanceSheetBuilder.chunkPages(rows)
        val monthLabel = DateUtils.formatMonthYear(yearMonth)

        val templateBytes = context.assets.open("JILN_Attendance_Sheet.docx").use { it.readBytes() }
        val docxBytes = DocxWriter.write(templateBytes, monthLabel, pages)

        val exportsDir = FolderAccess.childDirectory(context, tree, BackupManager.EXPORTS_DIR)
        val fileName = "JILN_Attendance_${DateUtils.formatFileMonth(yearMonth)}.docx"
        val uri = FolderAccess.createOrReplaceFile(
            context,
            exportsDir,
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            fileName
        )
        FolderAccess.writeBytes(context, uri, docxBytes)
        return fileName
    }

    suspend fun buildSheetRows(yearMonth: YearMonth): List<ph.jiln.attendance.export.SheetRow> {
        val membersOnce = database.memberDao().getAllOnce()
        val attendanceOnce = database.attendanceDao().getAllOnce()
        return AttendanceSheetBuilder.buildRows(membersOnce, attendanceOnce, yearMonth)
    }
}
