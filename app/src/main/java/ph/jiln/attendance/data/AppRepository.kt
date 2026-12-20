package ph.jiln.attendance.data

import android.content.Context
import android.net.Uri
import androidx.room.Room
import androidx.room.withTransaction
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import ph.jiln.attendance.export.AttendanceSheetBuilder
import ph.jiln.attendance.export.DocxWriter
import ph.jiln.attendance.export.ExportPeriod
import ph.jiln.attendance.export.QrCardImageFiles
import ph.jiln.attendance.export.QrCardImageWriter
import ph.jiln.attendance.export.QrCardPdfWriter
import ph.jiln.attendance.export.QrCardSelection
import ph.jiln.attendance.export.QrExportSpec
import ph.jiln.attendance.report.PdfWriter
import ph.jiln.attendance.report.ReportBuilder
import ph.jiln.attendance.report.ReportCsv
import ph.jiln.attendance.report.ReportDocument
import ph.jiln.attendance.report.ReportFormat
import ph.jiln.attendance.report.ReportSpec
import java.io.File
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

/** Outcome of scanning one member QR code at the door. Scanning never toggles. */
enum class QrScanStatus {
    /** Marked present by this scan. */
    PRESENT,

    /** Already marked present for the selected Sunday; nothing changed. */
    ALREADY_PRESENT,

    /** Token belongs to an archived member; not marked. */
    INACTIVE,

    /** Token not recognized (unknown, retired by regeneration, or not a JILN code). */
    UNKNOWN
}

data class QrScanResult(
    val status: QrScanStatus,
    val memberName: String? = null
)

class AppRepository(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val database: JilnDatabase = Room.databaseBuilder(
        context.applicationContext,
        JilnDatabase::class.java,
        "jiln_attendance.db"
    ).addMigrations(JilnDatabase.MIGRATION_1_2)
        .build()

    val settingsRepository = SettingsRepository(context)
    val backupManager = BackupManager(context)

    private val dirty = AtomicBoolean(false)
    private var backupJob: Job? = null

    val settings: Flow<AppSettings> = settingsRepository.settings
    val members: Flow<List<Member>> = database.memberDao().observeAll()
    val attendance: Flow<List<AttendanceRecord>> = database.attendanceDao().observeAll()

    /**
     * One-time housekeeping right after (possible) v1→v2 migration: assign
     * QR tokens to members that have none and re-derive birthdate-based
     * profiles. Runs immediately; [awaitStartupNormalization] lets startup,
     * scanning and card export wait for it so a freshly migrated member can
     * never be scanned "unknown" just because housekeeping is still running.
     */
    private val startupNormalization: Deferred<Unit> = scope.async {
        runCatching { normalizeAllMembers() }
        Unit
    }

    suspend fun awaitStartupNormalization() {
        startupNormalization.await()
    }

    // ---------- Members ----------

    /**
     * Applies [ProfileRules] plus token guarantees for a single write:
     * birthdate-derived primary, sanitized FT/VISIT secondary, a valid QR
     * token (preserving the member's existing token on edit), unique
     * against every other member.
     */
    private suspend fun normalizedForWrite(member: Member): Member {
        val existing = if (member.id > 0) database.memberDao().getById(member.id) else null
        val withToken = member.copy(
            qrToken = QrTokens.validTokenOrNull(member.qrToken)
                ?: existing?.qrToken
                ?: member.qrToken
        )
        var normalized = ProfileRules.normalize(withToken, LocalDate.now())
        var token = normalized.qrToken
        var guard = 0
        while (token == null ||
            database.memberDao().findByQrTokenExcluding(token, member.id) != null
        ) {
            token = QrTokens.generate()
            guard++
            if (guard > 100) break
        }
        if (token != normalized.qrToken) {
            normalized = normalized.copy(qrToken = token)
        }
        return normalized
    }

    /**
     * Re-derives every member's birthdate-based profile and fills in any
     * missing/invalid/duplicate QR tokens. Returns how many rows changed.
     * Runs once at startup (post-migration) and before QR card exports.
     */
    suspend fun normalizeAllMembers(today: LocalDate = LocalDate.now()): Int {
        val all = database.memberDao().getAllOnce().sortedBy { it.id }
        val normalized = ProfileRules.normalizeCollection(all, today)
        var changed = 0
        val now = System.currentTimeMillis()
        database.withTransaction {
            for ((before, after) in all.zip(normalized)) {
                if (before != after) {
                    database.memberDao().update(after.copy(updatedAt = now))
                    changed++
                }
            }
        }
        if (changed > 0) markDirtyAndScheduleBackup()
        return changed
    }

    suspend fun addMember(member: Member): Long {
        val id = database.memberDao().insert(normalizedForWrite(member))
        markDirtyAndScheduleBackup()
        return id
    }

    suspend fun updateMember(member: Member) {
        val normalized = normalizedForWrite(member)
        database.memberDao().update(normalized.copy(updatedAt = System.currentTimeMillis()))
        markDirtyAndScheduleBackup()
    }

    /**
     * Issues a brand-new QR token for [memberId]. Every previously printed
     * card/sticker for that member stops working immediately.
     */
    suspend fun regenerateQrToken(memberId: Long) {
        val member = database.memberDao().getById(memberId) ?: return
        var token = QrTokens.generate()
        var guard = 0
        while (database.memberDao().findByQrTokenExcluding(token, memberId) != null && guard < 100) {
            token = QrTokens.generate()
            guard++
        }
        val normalized = ProfileRules.normalize(member, LocalDate.now())
        database.memberDao().update(
            normalized.copy(qrToken = token, updatedAt = System.currentTimeMillis())
        )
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

    /**
     * Door scan: looks the member up by QR token and marks them present for
     * [dateEpochDay] in one transaction. A repeat scan reports
     * [QrScanStatus.ALREADY_PRESENT] and never toggles the mark off (the
     * insert-ignore against the unique member+date index makes this
     * race-proof even if the same card is scanned twice in a row).
     */
    suspend fun scanQrToken(token: String, dateEpochDay: Long): QrScanResult {
        awaitStartupNormalization()
        return database.withTransaction {
            val member = database.memberDao().findByQrToken(token)
                ?: return@withTransaction QrScanResult(QrScanStatus.UNKNOWN)
            if (member.isArchived) {
                return@withTransaction QrScanResult(QrScanStatus.INACTIVE, member.name)
            }
            val inserted = database.attendanceDao().insertIfAbsent(
                AttendanceRecord(memberId = member.id, dateEpochDay = dateEpochDay)
            )
            if (inserted == -1L) {
                QrScanResult(QrScanStatus.ALREADY_PRESENT, member.name)
            } else {
                QrScanResult(QrScanStatus.PRESENT, member.name)
            }
        }.also { result ->
            if (result.status == QrScanStatus.PRESENT) markDirtyAndScheduleBackup()
        }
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

    /** A settings-only change (appearance/backup options) so the next auto-backup captures it. */
    fun markSettingsChanged() = markDirtyAndScheduleBackup()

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
            folderUri, membersOnce, attendanceOnce, keep = current.keepBackups, settings = current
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
        val payload = backupManager.parseBackup(text)
        // Restored members go through the same rules as any write: old
        // backups (no tokens, single profile) gain fresh tokens and
        // birthdate-derived primaries; duplicates are re-issued tokens.
        val members = ProfileRules.normalizeCollection(payload.members, LocalDate.now())
        val records = payload.attendance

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
        payload.settings?.let { settingsRepository.applyBackupSettings(it) }
        dirty.set(true)
        scheduleAutoBackup()
    }

    // ---------- Export ----------

    suspend fun exportDocx(period: ExportPeriod): String {
        val current = settingsRepository.settings.first()
        val folderUri = current.folderUriString
            ?: throw BackupException("No export folder selected yet. Choose a folder in Settings.")
        val tree = FolderAccess.tree(context, folderUri)
            ?: throw BackupException("The selected folder is no longer available. Please choose it again in Settings.")

        val membersOnce = database.memberDao().getAllOnce()
        val attendanceOnce = database.attendanceDao().getAllOnce()
        val rows = AttendanceSheetBuilder.buildRows(membersOnce, attendanceOnce, period)
        val pages = AttendanceSheetBuilder.chunkPages(rows)

        val templateBytes = context.assets.open("JILN_Attendance_Sheet.docx").use { it.readBytes() }
        val docxBytes = DocxWriter.write(templateBytes, period, pages)

        val exportsDir = FolderAccess.childDirectory(context, tree, BackupManager.EXPORTS_DIR)
        val fileName = period.fileName
        val uri = FolderAccess.createOrReplaceFile(
            context,
            exportsDir,
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document",
            fileName
        )
        FolderAccess.writeBytes(context, uri, docxBytes)
        return fileName
    }

    suspend fun buildSheetRows(period: ExportPeriod): List<ph.jiln.attendance.export.SheetRow> {
        val membersOnce = database.memberDao().getAllOnce()
        val attendanceOnce = database.attendanceDao().getAllOnce()
        return AttendanceSheetBuilder.buildRows(membersOnce, attendanceOnce, period)
    }

    // ---------- Reports ----------

    suspend fun buildReport(spec: ReportSpec): ReportDocument {
        val membersOnce = database.memberDao().getAllOnce()
        val attendanceOnce = database.attendanceDao().getAllOnce()
        return ReportBuilder.build(
            spec = spec,
            members = membersOnce,
            attendance = attendanceOnce,
            today = java.time.LocalDate.now()
        )
    }

    private fun loadLogoBitmap(): android.graphics.Bitmap? =
        runCatching {
            context.assets.open("logo_embedded.png").use { stream ->
                android.graphics.BitmapFactory.decodeStream(stream)
            }
        }.getOrNull()

    /** Renders a report to bytes in the chosen format (for share/export). */
    suspend fun reportBytes(spec: ReportSpec, format: ReportFormat): ByteArray {
        val document = buildReport(spec)
        return when (format) {
            ReportFormat.PDF -> PdfWriter.write(document, loadLogoBitmap())
            ReportFormat.CSV -> ReportCsv.write(document)
        }
    }

    /**
     * Writes a report into the Exports subfolder of the chosen folder.
     * Returns the file name written.
     */
    suspend fun exportReport(spec: ReportSpec, format: ReportFormat): String {
        val current = settingsRepository.settings.first()
        val folderUri = current.folderUriString
            ?: throw BackupException("No export folder selected yet. Choose a folder in Settings.")
        val tree = FolderAccess.tree(context, folderUri)
            ?: throw BackupException("The selected folder is no longer available. Please choose it again in Settings.")

        val bytes = reportBytes(spec, format)
        val exportsDir = FolderAccess.childDirectory(context, tree, BackupManager.EXPORTS_DIR)
        val fileName = spec.fileName(format)
        val uri = FolderAccess.createOrReplaceFile(context, exportsDir, format.mimeType, fileName)
        FolderAccess.writeBytes(context, uri, bytes)
        return fileName
    }

    /**
     * Writes a temporary copy of a report into the app cache for sharing via
     * FileProvider. Returns the file (caller turns it into a content URI).
     */
    suspend fun writeReportTempFile(spec: ReportSpec, format: ReportFormat): File {
        val bytes = reportBytes(spec, format)
        val dir = File(context.cacheDir, "shared_reports")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, spec.fileName(format))
        file.writeBytes(bytes)
        return file
    }

    // ---------- QR cards / stickers ----------

    /**
     * Active members selected for [spec] (optional profile filter matches
     * either check), alphabetical, with profiles/tokens guaranteed current.
     */
    suspend fun loadQrMembers(spec: QrExportSpec): List<Member> {
        awaitStartupNormalization()
        normalizeAllMembers()
        val all = database.memberDao().getAllOnce()
        return QrCardSelection.select(all, spec)
    }

    suspend fun qrCardBytes(spec: QrExportSpec): ByteArray {
        val members = loadQrMembers(spec)
        return QrCardPdfWriter.write(members, spec.layout, loadLogoBitmap())
    }

    /** Writes the ID-card/sticker PDF into the Exports subfolder. Returns the file name. */
    suspend fun exportQrCards(spec: QrExportSpec): String {
        val current = settingsRepository.settings.first()
        val folderUri = current.folderUriString
            ?: throw BackupException("No export folder selected yet. Choose a folder in Settings.")
        val tree = FolderAccess.tree(context, folderUri)
            ?: throw BackupException("The selected folder is no longer available. Please choose it again in Settings.")

        val bytes = qrCardBytes(spec)
        val exportsDir = FolderAccess.childDirectory(context, tree, BackupManager.EXPORTS_DIR)
        val fileName = spec.fileName
        val uri = FolderAccess.createOrReplaceFile(context, exportsDir, "application/pdf", fileName)
        FolderAccess.writeBytes(context, uri, bytes)
        return fileName
    }

    /**
     * Writes one PNG per selected member into Exports/[folder], each rendered
     * with the same card/sticker layout as the PDF. Returns the folder name.
     */
    suspend fun exportQrCardImages(spec: QrExportSpec): String {
        val current = settingsRepository.settings.first()
        val folderUri = current.folderUriString
            ?: throw BackupException("No export folder selected yet. Choose a folder in Settings.")
        val tree = FolderAccess.tree(context, folderUri)
            ?: throw BackupException("The selected folder is no longer available. Please choose it again in Settings.")

        val members = loadQrMembers(spec)
        if (members.isEmpty()) throw BackupException("No active members to export.")
        val exportsDir = FolderAccess.childDirectory(context, tree, BackupManager.EXPORTS_DIR)
        val baseDir = FolderAccess.childDirectory(context, exportsDir, QrCardImageFiles.folderName(spec))
        val logo = loadLogoBitmap()
        members.forEachIndexed { index, member ->
            val bytes = QrCardImageWriter.writeCard(member, spec.layout, logo)
            val fileName = QrCardImageFiles.imageName(index, member)
            val uri = FolderAccess.createOrReplaceFile(context, baseDir, "image/png", fileName)
            FolderAccess.writeBytes(context, uri, bytes)
        }
        return QrCardImageFiles.folderName(spec)
    }

    /** Temporary QR-card PDF in the shared cache folder (for the share sheet). */
    suspend fun writeQrCardsTempFile(spec: QrExportSpec): File {
        val bytes = qrCardBytes(spec)
        val dir = File(context.cacheDir, "shared_reports")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, spec.fileName)
        file.writeBytes(bytes)
        return file
    }
}
