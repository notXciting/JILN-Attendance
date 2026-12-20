package ph.jiln.attendance.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ph.jiln.attendance.data.AppRepository
import ph.jiln.attendance.data.AppSettings
import ph.jiln.attendance.data.BackupFrequency
import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.BackupFileInfo
import ph.jiln.attendance.data.BackupSummary
import ph.jiln.attendance.data.Member
import ph.jiln.attendance.data.QrScanResult
import ph.jiln.attendance.export.ExportPeriod
import ph.jiln.attendance.export.QrExportSpec
import ph.jiln.attendance.export.SheetRow
import ph.jiln.attendance.report.ReportDocument
import ph.jiln.attendance.report.ReportFormat
import ph.jiln.attendance.report.ReportSpec
import java.io.File

class AppViewModel(application: Application) : AndroidViewModel(application) {

    val repository = AppRepository(application)

    val members: StateFlow<List<Member>> = repository.members.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )
    val attendance: StateFlow<List<AttendanceRecord>> = repository.attendance.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )
    // Null until DataStore first emits, so the UI never flashes onboarding
    // defaults on cold start.
    val settings: StateFlow<AppSettings?> = repository.settings.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), null
    )

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    init {
        // Daily/weekly auto-backup: take the scheduled backup when the app
        // is opened and one is due. Runs in the background, silently.
        // Startup normalization (QR tokens + birthdate profiles after a
        // migration/restore) runs first so that backup already carries it.
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.awaitStartupNormalization() }
            runCatching { repository.checkScheduledBackup() }
        }
    }

    fun clearMessage() {
        _message.value = null
    }

    private fun showMessage(text: String) {
        _message.value = text
    }

    fun flushBackupOnStop() = repository.flushBackupOnStop()

    // ---------- Settings / folder ----------

    fun setFolder(uriString: String, name: String?) {
        viewModelScope.launch {
            repository.settingsRepository.setFolder(uriString, name)
            runCatching { repository.writeBackupNow() }
                .onSuccess { showMessage("Folder set. Backup saved: $it") }
                .onFailure { error -> showMessage(error.message ?: "Folder saved.") }
        }
    }

    fun clearFolder() {
        viewModelScope.launch { repository.settingsRepository.clearFolder() }
    }

    fun setAutoBackup(enabled: Boolean) {
        viewModelScope.launch {
            repository.settingsRepository.setAutoBackup(enabled)
            repository.markSettingsChanged()
        }
    }

    fun setAutoBackupFrequency(frequency: BackupFrequency) {
        viewModelScope.launch {
            repository.settingsRepository.setAutoBackupFrequency(frequency)
            repository.markSettingsChanged()
            // Switching to Daily/Weekly may make a backup due right away.
            runCatching { repository.checkScheduledBackup() }
        }
    }

    fun setKeepBackups(count: Int) {
        viewModelScope.launch {
            repository.settingsRepository.setKeepBackups(count)
            repository.markSettingsChanged()
            withContext(Dispatchers.IO) { runCatching { repository.pruneToRetention() } }
            showMessage("Keeping the last $count backups.")
        }
    }

    fun finishOnboarding() {
        viewModelScope.launch { repository.settingsRepository.setOnboardingDone(true) }
    }

    // ---------- Appearance ----------

    fun setThemeMode(mode: ph.jiln.attendance.data.ThemeMode) {
        viewModelScope.launch {
            repository.settingsRepository.setThemeMode(mode)
            repository.markSettingsChanged()
        }
    }

    fun setAccent(accent: ph.jiln.attendance.data.AccentTheme) {
        viewModelScope.launch {
            repository.settingsRepository.setAccent(accent)
            repository.markSettingsChanged()
        }
    }

    fun setTextSize(option: ph.jiln.attendance.data.TextSizeOption) {
        viewModelScope.launch {
            repository.settingsRepository.setTextSize(option)
            repository.markSettingsChanged()
        }
    }

    fun setUiSize(option: ph.jiln.attendance.data.UiSizeOption) {
        viewModelScope.launch {
            repository.settingsRepository.setUiSize(option)
            repository.markSettingsChanged()
        }
    }

    fun setTabLabelMode(mode: ph.jiln.attendance.data.TabLabelMode) {
        viewModelScope.launch {
            repository.settingsRepository.setTabLabelMode(mode)
            repository.markSettingsChanged()
        }
    }

    fun resetAppearance() {
        viewModelScope.launch {
            repository.settingsRepository.resetAppearance()
            repository.markSettingsChanged()
            showMessage("Appearance reset to defaults.")
        }
    }

    fun backupNow(onDone: ((String) -> Unit)? = null) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { repository.writeBackupNow() }
                .onSuccess { fileName ->
                    _busy.value = false
                    showMessage("Backup saved: $fileName")
                    onDone?.invoke(fileName)
                }
                .onFailure { error ->
                    _busy.value = false
                    showMessage(error.message ?: "Backup failed.")
                }
        }
    }

    suspend fun listBackups(folderUriString: String): List<BackupFileInfo> =
        withContext(Dispatchers.IO) { repository.backupsInFolderBlocking(folderUriString) }

    suspend fun summarizeBackup(uri: Uri): BackupSummary? =
        runCatching { repository.summarizeBackup(uri) }.getOrNull()

    fun summarizePendingRestore(uri: Uri, callback: (BackupSummary?) -> Unit) {
        viewModelScope.launch {
            callback(runCatching { repository.summarizeBackup(uri) }.getOrNull())
        }
    }

    fun restoreFromUri(uri: Uri, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { repository.restoreFromUri(uri) }
                .onSuccess {
                    _busy.value = false
                    showMessage("Backup restored.")
                    onDone?.invoke()
                }
                .onFailure { error ->
                    _busy.value = false
                    showMessage(error.message ?: "Restore failed.")
                }
        }
    }

    // ---------- Members ----------

    fun addMember(member: Member, onDone: ((Long) -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { repository.addMember(member) }
                .onSuccess { id ->
                    showMessage("${member.name} added.")
                    onDone?.invoke(id)
                }
                .onFailure { showMessage(it.message ?: "Could not save member.") }
        }
    }

    fun updateMember(member: Member, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { repository.updateMember(member) }
                .onSuccess {
                    showMessage("Member updated.")
                    onDone?.invoke()
                }
                .onFailure { showMessage(it.message ?: "Could not update member.") }
        }
    }

    fun setArchived(id: Long, archived: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setArchived(id, archived) }
                .onFailure { showMessage(it.message ?: "Could not update member.") }
        }
    }

    fun deleteMember(id: Long, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { repository.deleteMember(id) }
                .onSuccess {
                    showMessage("Member deleted.")
                    onDone?.invoke()
                }
                .onFailure { showMessage(it.message ?: "Could not delete member.") }
        }
    }

    /** Issues a new QR token; previously printed cards for this member stop working. */
    fun regenerateQr(memberId: Long, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { repository.regenerateQrToken(memberId) }
                .onSuccess {
                    showMessage("QR code regenerated. Print a new card from the Export tab.")
                    onDone?.invoke()
                }
                .onFailure { showMessage(it.message ?: "Could not regenerate QR code.") }
        }
    }

    suspend fun findDuplicate(name: String, excludeId: Long): Member? =
        repository.findDuplicate(name, excludeId)

    fun checkDuplicateThen(name: String, excludeId: Long, callback: (Member?) -> Unit) {
        viewModelScope.launch {
            callback(runCatching { repository.findDuplicate(name, excludeId) }.getOrNull())
        }
    }

    // ---------- Attendance ----------

    fun setPresent(memberId: Long, dateEpochDay: Long, present: Boolean) {
        viewModelScope.launch { repository.setPresent(memberId, dateEpochDay, present) }
    }

    fun markAllPresent(memberIds: List<Long>, dateEpochDay: Long) {
        viewModelScope.launch {
            repository.markAllPresent(memberIds, dateEpochDay)
            showMessage("Everyone marked present.")
        }
    }

    fun clearDate(dateEpochDay: Long) {
        viewModelScope.launch {
            repository.clearDate(dateEpochDay)
            showMessage("Attendance cleared for this Sunday.")
        }
    }

    /** Door scan: marks [token]'s member present (idempotent) and reports back on the main thread. */
    fun scanQr(token: String, dateEpochDay: Long, callback: (QrScanResult) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { repository.scanQrToken(token, dateEpochDay) }
                .getOrElse { QrScanResult(ph.jiln.attendance.data.QrScanStatus.UNKNOWN) }
            withContext(Dispatchers.Main) { callback(result) }
        }
    }

    // ---------- Export ----------

    suspend fun loadSheetRows(period: ExportPeriod): List<SheetRow> =
        repository.buildSheetRows(period)

    fun export(period: ExportPeriod, onDone: ((String) -> Unit)? = null) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { repository.exportDocx(period) }
                .onSuccess { fileName ->
                    _busy.value = false
                    showMessage("Exported: $fileName")
                    onDone?.invoke(fileName)
                }
                .onFailure { error ->
                    _busy.value = false
                    showMessage(error.message ?: "Export failed.")
                }
        }
    }

    // ---------- Reports ----------

    suspend fun loadReport(spec: ReportSpec): ReportDocument =
        withContext(Dispatchers.IO) { repository.buildReport(spec) }

    fun exportReport(spec: ReportSpec, format: ReportFormat, onDone: ((String) -> Unit)? = null) {
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                withContext(Dispatchers.IO) { repository.exportReport(spec, format) }
            }
                .onSuccess { fileName ->
                    _busy.value = false
                    showMessage("Report saved: $fileName")
                    onDone?.invoke(fileName)
                }
                .onFailure { error ->
                    _busy.value = false
                    showMessage(error.message ?: "Report export failed.")
                }
        }
    }

    /** Builds a temp report file for sharing; callback runs on main. */
    fun prepareReportShare(
        spec: ReportSpec,
        format: ReportFormat,
        callback: (File?, String?) -> Unit
    ) {
        viewModelScope.launch {
            _busy.value = true
            val result = runCatching {
                withContext(Dispatchers.IO) { repository.writeReportTempFile(spec, format) }
            }
            _busy.value = false
            result.onSuccess { file -> callback(file, null) }
                .onFailure { error -> callback(null, error.message ?: "Could not prepare share file.") }
        }
    }

    // ---------- QR cards / stickers ----------

    suspend fun loadQrMembers(spec: QrExportSpec): List<Member> =
        withContext(Dispatchers.IO) { repository.loadQrMembers(spec) }

    fun exportQrCards(spec: QrExportSpec, onDone: ((String) -> Unit)? = null) {
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                withContext(Dispatchers.IO) { repository.exportQrCards(spec) }
            }
                .onSuccess { fileName ->
                    _busy.value = false
                    showMessage("QR cards saved: $fileName")
                    onDone?.invoke(fileName)
                }
                .onFailure { error ->
                    _busy.value = false
                    showMessage(error.message ?: "QR card export failed.")
                }
        }
    }

    fun exportQrCardImages(spec: QrExportSpec, onDone: ((String) -> Unit)? = null) {
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                withContext(Dispatchers.IO) { repository.exportQrCardImages(spec) }
            }
                .onSuccess { folderName ->
                    _busy.value = false
                    showMessage("ID card images saved: $folderName")
                    onDone?.invoke(folderName)
                }
                .onFailure { error ->
                    _busy.value = false
                    showMessage(error.message ?: "ID card image export failed.")
                }
        }
    }

    /** Builds a temp QR-card PDF for sharing; callback runs on main. */
    fun prepareQrShare(spec: QrExportSpec, callback: (File?, String?) -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            val result = runCatching {
                withContext(Dispatchers.IO) { repository.writeQrCardsTempFile(spec) }
            }
            _busy.value = false
            result.onSuccess { file -> callback(file, null) }
                .onFailure { error -> callback(null, error.message ?: "Could not prepare share file.") }
        }
    }
}
