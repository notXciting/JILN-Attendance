package ph.jiln.attendance.ui

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ph.jiln.attendance.data.AppLockRules
import ph.jiln.attendance.data.AppRepository
import ph.jiln.attendance.data.AppSettings
import ph.jiln.attendance.data.LockTimeout
import ph.jiln.attendance.data.MemberCsv
import ph.jiln.attendance.data.RecoveryCode
import ph.jiln.attendance.data.BackupFrequency
import ph.jiln.attendance.data.AttendanceRecord
import ph.jiln.attendance.data.AttendanceSession
import ph.jiln.attendance.data.AttendanceSnapshot
import ph.jiln.attendance.data.AttendanceStatus
import ph.jiln.attendance.data.BackupFileInfo
import ph.jiln.attendance.data.BackupSummary
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.QrScanResult
import ph.jiln.attendance.export.ExportPeriod
import ph.jiln.attendance.export.QrExportSpec
import ph.jiln.attendance.export.SheetRow
import ph.jiln.attendance.report.ReportDocument
import ph.jiln.attendance.report.ReportFormat
import ph.jiln.attendance.report.ReportKind
import ph.jiln.attendance.report.ReportSetupState
import ph.jiln.attendance.report.ReportSpec
import java.io.File

class AppViewModel(application: Application) : AndroidViewModel(application) {

    val repository = AppRepository(application)

    val people: StateFlow<List<Person>> = repository.people.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )
    val members: StateFlow<List<Person>> = people
    val attendance: StateFlow<List<AttendanceRecord>> = repository.attendance.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )
    val gatherings: StateFlow<List<ph.jiln.attendance.data.Gathering>> =
        repository.gatherings.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
        )
    val locations: StateFlow<List<ph.jiln.attendance.data.Location>> =
        repository.locations.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
        )
    val gatheringTypes: StateFlow<List<ph.jiln.attendance.data.GatheringType>> =
        repository.gatheringTypes.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
        )
    // Null until DataStore first emits, so the UI never flashes onboarding
    // defaults on cold start.
    val settings: StateFlow<AppSettings?> = repository.settings.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), null
    )
    // Care Queue durability (schema v6): follow-up tasks and the contact log.
    val followUpTasks: StateFlow<List<ph.jiln.attendance.data.FollowUpTask>> =
        repository.followUpTasks.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
        )
    val contactLogs: StateFlow<List<ph.jiln.attendance.data.ContactLog>> =
        repository.contactLogs.stateIn(
            viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
        )
    /** Recently deleted people (not merged into anyone) for the Trash list (1.4). */
    val trashedPeople: StateFlow<List<Person>> = repository.trashedPeople.stateIn(
        viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList()
    )

    private val _message = MutableStateFlow<String?>(null)
    val message: StateFlow<String?> = _message

    private val _busy = MutableStateFlow(false)
    val busy: StateFlow<Boolean> = _busy

    // Attendance 2.0 session undo: one entry per marking action, newest last.
    // Each entry keeps the row state before the action so Undo can put it back.
    private val attendanceUndoStack = ArrayDeque<Pair<String, List<AttendanceSnapshot>>>()
    private val _attendanceUndoCount = MutableStateFlow(0)
    val attendanceUndoCount: StateFlow<Int> = _attendanceUndoCount

    // One-shot notice: a restored encrypted backup's password was kept on this
    // phone (there was none before). AppRoot shows the dialog with OK /
    // Change password and clears it.
    private val _backupPasswordKept = MutableStateFlow(false)
    val backupPasswordKept: StateFlow<Boolean> = _backupPasswordKept

    // Last-used filters per report page (non-Overall). Dates are never kept:
    // a page reopens on the current period. Backed by DataStore so they
    // survive a restart.
    private val reportFilters = mutableMapOf<ph.jiln.attendance.report.ReportKind, ph.jiln.attendance.report.ReportSetupState>()

    init {
        // Daily/weekly auto-backup: take the scheduled backup when the app
        // is opened and one is due. Runs in the background, silently.
        // Startup normalization (QR tokens + birthdate profiles after a
        // migration/restore) runs first so that backup already carries it.
        viewModelScope.launch(Dispatchers.IO) {
            // A backup password saved as plain text by an older build is
            // upgraded to a Keystore-protected value before anything reads it.
            runCatching { repository.settingsRepository.migrateLegacyBackupPassword() }
            runCatching { repository.awaitStartupNormalization() }
            runCatching { repository.checkScheduledBackup() }
        }
        viewModelScope.launch(Dispatchers.IO) {
            val loaded = runCatching {
                ph.jiln.attendance.data.ReportFilterMemory.decodeMap(
                    repository.settingsRepository.reportLastFiltersJson()
                )
            }.getOrDefault(emptyMap())
            synchronized(reportFilters) {
                for ((kind, state) in loaded) if (!reportFilters.containsKey(kind)) reportFilters[kind] = state
            }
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
            runCatching { repository.writeBackupNow(requireData = true) }
                .onSuccess { fileName ->
                    showMessage(
                        if (fileName != null) "Folder set. Backup saved: $fileName"
                        else "Folder set."
                    )
                }
                .onFailure { error -> showMessage(error.message ?: "Folder saved.") }
        }
    }

    fun clearFolder() {
        viewModelScope.launch { repository.settingsRepository.clearFolder() }
    }

    suspend fun folderAccessState(): ph.jiln.attendance.data.FolderAccessState =
        repository.folderAccessState()

    /** Verifies the saved folder and reports the result in the snackbar. */
    fun checkFolderAccess() {
        viewModelScope.launch {
            when (repository.folderAccessState()) {
                ph.jiln.attendance.data.FolderAccessState.OK ->
                    showMessage("Folder is accessible: backups and exports can be written.")
                ph.jiln.attendance.data.FolderAccessState.LOST ->
                    showMessage("Folder access was lost. Choose the folder again in Settings.")
                ph.jiln.attendance.data.FolderAccessState.NO_FOLDER ->
                    showMessage("No backup folder selected yet.")
            }
        }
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

    // ---------- First-run setup ----------

    fun setupWithLocationName(name: String, onError: (String) -> Unit = {}) {
        val error = ph.jiln.attendance.data.SetupRules.locationNameError(name)
        if (error != null) {
            onError(error)
            return
        }
        // Extra spaces are trimmed and collapsed before saving.
        val normalized = ph.jiln.attendance.data.SetupRules.normalizeLocationName(name)
        viewModelScope.launch {
            runCatching { repository.setupWithLocationName(normalized) }
                .onFailure { onError(it.message ?: "Could not set up this phone.") }
        }
    }

    /**
     * Reads a backup's summary without changing anything. With an encrypted
     * file [password] must be given; a wrong password comes back as the error
     * message.
     */
    fun inspectBackup(
        uri: Uri,
        password: String? = null,
        callback: (BackupSummary?, List<String>?, String?) -> Unit
    ) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { repository.inspectBackup(uri, password) } }
                .onSuccess { (summary, names) -> callback(summary, names, null) }
                .onFailure { callback(null, null, it.message ?: "Could not read this backup.") }
        }
    }

    fun setupFromBackup(uri: Uri, password: String? = null, onError: (String) -> Unit = {}) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { withContext(Dispatchers.IO) { repository.setupFromBackup(uri, password) } }
                .onSuccess { passwordKept ->
                    _busy.value = false
                    if (passwordKept) _backupPasswordKept.value = true
                }
                .onFailure {
                    _busy.value = false
                    onError(it.message ?: "Could not restore this backup.")
                }
        }
    }

    /** Clears the "backup password kept" dialog once it has been seen. */
    fun dismissBackupPasswordKept() {
        _backupPasswordKept.value = false
    }

    fun renameLocation(name: String, onError: (String) -> Unit = {}) {
        val error = ph.jiln.attendance.data.SetupRules.locationNameError(name)
        if (error != null) {
            onError(error)
            return
        }
        viewModelScope.launch {
            runCatching { repository.renameLocation(name) }
                .onSuccess { showMessage("Location renamed.") }
                .onFailure {
                    val message = it.message ?: "Could not rename the location."
                    onError(message)
                    showMessage(message)
                }
        }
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
            runCatching { repository.writeBackupNow(requireData = true) }
                .onSuccess { fileName ->
                    _busy.value = false
                    if (fileName == null) {
                        showMessage("No data to back up yet — add a member or mark attendance first.")
                    } else {
                        showMessage("Backup saved: $fileName")
                        onDone?.invoke(fileName)
                    }
                }
                .onFailure { error ->
                    _busy.value = false
                    showMessage(error.message ?: "Backup failed.")
                }
        }
    }

    suspend fun listBackups(folderUriString: String): List<BackupFileInfo> =
        withContext(Dispatchers.IO) { repository.backupsInFolderBlocking(folderUriString) }

    suspend fun summarizeBackup(uri: Uri, password: String? = null): BackupSummary? =
        runCatching { repository.summarizeBackup(uri, password) }.getOrNull()

    suspend fun backupIsEncrypted(uri: Uri): Boolean = repository.backupIsEncrypted(uri)

    suspend fun latestBackupFile(): File? =
        runCatching { repository.writeLatestBackupTempFile() }.getOrNull()

    /** Returns null on success, or the user-facing error message. */
    suspend fun summarizeBackupOrError(uri: Uri, password: String? = null): Pair<BackupSummary?, String?> =
        runCatching { repository.summarizeBackup(uri, password) }
            .fold({ it to null }, { null to (it.message ?: "Could not read this backup.") })

    fun summarizePendingRestore(uri: Uri, password: String? = null, callback: (BackupSummary?) -> Unit) {
        viewModelScope.launch {
            callback(runCatching { repository.summarizeBackup(uri, password) }.getOrNull())
        }
    }

    fun setBackupPassword(password: String?, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { repository.settingsRepository.setBackupPassword(password) }
                .onSuccess {
                    showMessage(if (password.isNullOrEmpty()) "Backup password removed." else "Backup password saved.")
                    onDone?.invoke()
                }
                .onFailure { showMessage(it.message ?: "Could not save the backup password.") }
        }
    }

    fun restoreFromUri(uri: Uri, password: String? = null, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { repository.restoreFromUri(uri, password) }
                .onSuccess { passwordKept ->
                    _busy.value = false
                    if (passwordKept) _backupPasswordKept.value = true else showMessage("Backup restored.")
                    onDone?.invoke()
                }
                .onFailure { error ->
                    _busy.value = false
                    showMessage(error.message ?: "Restore failed.")
                }
        }
    }

    // ---------- Members / people ----------

    fun addPerson(person: Person, onDone: ((String) -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { repository.addPerson(person) }
                .onSuccess { uuid ->
                    showMessage("${person.name} added.")
                    onDone?.invoke(uuid)
                }
                .onFailure { showMessage(it.message ?: "Could not save member.") }
        }
    }

    fun addMember(member: Person, onDone: ((String) -> Unit)? = null) = addPerson(member, onDone)

    fun updatePerson(person: Person, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { repository.updatePerson(person) }
                .onSuccess {
                    showMessage("Member updated.")
                    onDone?.invoke()
                }
                .onFailure { showMessage(it.message ?: "Could not update member.") }
        }
    }

    fun updateMember(member: Person, onDone: (() -> Unit)? = null) = updatePerson(member, onDone)

    fun setArchived(personUuid: String, archived: Boolean) {
        viewModelScope.launch {
            runCatching { repository.setArchived(personUuid, archived) }
                .onFailure { showMessage(it.message ?: "Could not update member.") }
        }
    }

    fun deletePerson(personUuid: String, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { repository.deletePerson(personUuid) }
                .onSuccess {
                    showMessage("Member deleted.")
                    onDone?.invoke()
                }
                .onFailure { showMessage(it.message ?: "Could not delete member.") }
        }
    }

    fun deleteMember(personUuid: String, onDone: (() -> Unit)? = null) =
        deletePerson(personUuid, onDone)

    /**
     * 5.0 multi-select delete: moves every UUID to the Trash as one action and
     * reports which ones were moved, so the Undo snackbar can restore them.
     */
    fun deleteMembers(personUuids: List<String>, onDone: (List<String>) -> Unit = {}) {
        viewModelScope.launch {
            val moved = mutableListOf<String>()
            for (uuid in personUuids.distinct()) {
                val ok = runCatching { repository.deletePerson(uuid) }.isSuccess
                if (ok) moved += uuid
            }
            showMessage(
                if (moved.size == 1) "1 member moved to Trash."
                else "${moved.size} members moved to Trash."
            )
            onDone(moved)
        }
    }

    /** Restores members moved to the Trash by a multi-select delete (Undo). */
    fun restoreMembers(personUuids: List<String>) {
        viewModelScope.launch {
            val restored = personUuids.count { uuid ->
                runCatching { repository.restorePerson(uuid) }.getOrDefault(false)
            }
            showMessage(
                if (restored == 1) "Member restored." else "$restored members restored."
            )
        }
    }

    fun promoteGuest(personUuid: String) {
        viewModelScope.launch {
            runCatching { repository.promoteGuest(personUuid) }
                .onSuccess { showMessage("Guest promoted to member.") }
                .onFailure { showMessage(it.message ?: "Could not promote guest.") }
        }
    }

    /** Issues a new QR token; previously printed cards for this person stop working. */
    fun regenerateQr(personUuid: String, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { repository.regenerateQrToken(personUuid) }
                .onSuccess {
                    showMessage("QR code regenerated. Print a new card from the Export tab.")
                    onDone?.invoke()
                }
                .onFailure { showMessage(it.message ?: "Could not regenerate QR code.") }
        }
    }

    /** Checks an old card payload for [personUuid] before asking to confirm. */
    fun checkImportQr(
        personUuid: String,
        scannedPayload: String,
        callback: (ph.jiln.attendance.data.QrImportCheck) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { repository.checkImportQrToken(personUuid, scannedPayload) }
                .getOrDefault(ph.jiln.attendance.data.QrImportCheck.Invalid)
            withContext(Dispatchers.Main) { callback(result) }
        }
    }

    /** Saves an old card's token for [personUuid] after the admin confirms. */
    fun importQr(personUuid: String, token: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = runCatching { repository.importQrToken(personUuid, token) }.getOrDefault(false)
            showMessage(
                if (ok) "Old QR code saved. The printed card works again."
                else "Could not save the old QR code."
            )
            onDone(ok)
        }
    }

    suspend fun findDuplicate(name: String, excludeUuid: String): Person? =
        repository.findDuplicate(name, excludeUuid)

    fun checkDuplicateThen(name: String, excludeUuid: String, callback: (Person?) -> Unit) {
        viewModelScope.launch {
            callback(runCatching { repository.findDuplicate(name, excludeUuid) }.getOrNull())
        }
    }

    // ---------- Duplicate review ----------

    fun loadDuplicateCandidates(callback: (List<Pair<Person, Person>>) -> Unit) {
        viewModelScope.launch {
            val list = runCatching {
                withContext(Dispatchers.IO) { repository.duplicateCandidates() }
            }.getOrDefault(emptyList())
            callback(list)
        }
    }

    /** Merge 2.0: merges [duplicateUuid] into [survivorUuid] with field choices; reports the audit id (null on failure). */
    fun combinePeople(
        survivorUuid: String,
        duplicateUuid: String,
        choice: ph.jiln.attendance.data.MergeChoice? = null,
        onDone: ((String?) -> Unit)? = null
    ) {
        viewModelScope.launch {
            runCatching { repository.combinePeople(survivorUuid, duplicateUuid, choice) }
                .onSuccess { auditId ->
                    if (auditId != null) {
                        showMessage("People merged. Undo is available in Duplicate review.")
                    } else {
                        showMessage("Could not merge these people.")
                    }
                    onDone?.invoke(auditId)
                }
                .onFailure { showMessage(it.message ?: "Could not combine people.") }
        }
    }

    fun loadMergeAudits(callback: (List<ph.jiln.attendance.data.MergeAudit>) -> Unit) {
        viewModelScope.launch {
            val list = runCatching {
                withContext(Dispatchers.IO) { repository.mergeAudits() }
            }.getOrDefault(emptyList())
            callback(list)
        }
    }

    /** Undoes a recent merge; reports whether it ran. */
    fun undoMerge(auditUuid: String, onDone: ((Boolean) -> Unit)? = null) {
        viewModelScope.launch {
            val ok = runCatching { repository.undoMerge(auditUuid) }.getOrDefault(false)
            showMessage(if (ok) "Merge undone." else "This merge can no longer be undone.")
            onDone?.invoke(ok)
        }
    }

    // ---------- Trash (recently deleted) ----------

    fun restorePerson(personUuid: String, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            val ok = runCatching { repository.restorePerson(personUuid) }.getOrDefault(false)
            showMessage(if (ok) "Member restored." else "Could not restore this member.")
            onDone?.invoke()
        }
    }

    fun removePersonForever(personUuid: String, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            val ok = runCatching { repository.removePersonForever(personUuid) }.getOrDefault(false)
            showMessage(if (ok) "Removed forever." else "Could not remove this member.")
            onDone?.invoke()
        }
    }

    fun emptyTrash(onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            val removed = runCatching { repository.emptyTrash() }.getOrDefault(0)
            showMessage(if (removed > 0) "Trash emptied. $removed removed forever." else "Trash is already empty.")
            onDone?.invoke()
        }
    }

    // ---------- Phase 2: locations / types / gatherings ----------

    fun saveGatheringType(type: ph.jiln.attendance.data.GatheringType, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { repository.saveGatheringType(type) }
                .onSuccess { showMessage("Gathering type saved."); onDone?.invoke() }
                .onFailure { showMessage(it.message ?: "Could not save gathering type.") }
        }
    }

    fun deleteGatheringType(typeUuid: String) {
        viewModelScope.launch {
            runCatching { repository.deleteGatheringType(typeUuid) }
                .onSuccess { showMessage("Gathering type removed.") }
                .onFailure { showMessage(it.message ?: "Could not remove gathering type.") }
        }
    }

    fun saveGathering(gathering: ph.jiln.attendance.data.Gathering, onDone: ((String) -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { repository.saveGathering(gathering) }
                .onSuccess { uuid -> showMessage("Gathering saved."); onDone?.invoke(uuid) }
                .onFailure { showMessage(it.message ?: "Could not save gathering.") }
        }
    }

    fun ensureSundayGathering(locationUuid: String, dateEpochDay: Long) {
        viewModelScope.launch {
            runCatching { repository.ensureSundayGathering(locationUuid, dateEpochDay) }
        }
    }

    fun deleteGathering(gatheringUuid: String, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { repository.deleteGathering(gatheringUuid) }
                .onSuccess { showMessage("Gathering removed."); onDone?.invoke() }
                .onFailure { showMessage(it.message ?: "Could not remove gathering.") }
        }
    }

    private fun pushAttendanceUndo(label: String, snapshots: List<AttendanceSnapshot>) {
        if (snapshots.isEmpty()) return
        attendanceUndoStack.addLast(label to snapshots)
        while (attendanceUndoStack.size > 30) attendanceUndoStack.removeFirst()
        _attendanceUndoCount.value = attendanceUndoStack.size
    }

    private suspend fun snapshotAttendance(pairs: List<Pair<String, String>>): List<AttendanceSnapshot> =
        runCatching { repository.snapshotAttendance(pairs) }.getOrDefault(emptyList())

    fun setAttendance(
        personUuid: String,
        gatheringUuid: String,
        present: Boolean
    ) {
        viewModelScope.launch {
            val snapshots = snapshotAttendance(listOf(personUuid to gatheringUuid))
            runCatching { repository.setAttendanceInGathering(personUuid, gatheringUuid, present) }
                .onSuccess {
                    val before = snapshots.firstOrNull()?.before
                    val changed = if (present) before?.isPresent != true else before?.deletedAt == null
                    if (changed) {
                        pushAttendanceUndo(
                            AttendanceSession.undoLabel(1, if (present) AttendanceStatus.PRESENT else null),
                            snapshots
                        )
                    }
                }
        }
    }

    /**
     * Marks one person PRESENT or ABSENT in a gathering, or unmarks them
     * when [status] is null (row quick sheet). One undo step per call.
     */
    fun markAttendance(
        personUuid: String,
        gatheringUuid: String,
        status: AttendanceStatus?,
        note: String? = null
    ) {
        viewModelScope.launch {
            val snapshots = snapshotAttendance(listOf(personUuid to gatheringUuid))
            runCatching {
                if (status == null) repository.unmarkAttendance(personUuid, gatheringUuid)
                else repository.setAttendanceStatus(personUuid, gatheringUuid, status, note = note)
            }.onSuccess {
                val before = snapshots.firstOrNull()?.before
                val cleanNote = note?.trim()?.ifBlank { null }
                val changed = when (status) {
                    null -> before != null && before.deletedAt == null
                    else -> before?.deletedAt != null || before?.statusEnum != status ||
                        (note != null && cleanNote != before?.note)
                }
                if (changed) pushAttendanceUndo(AttendanceSession.undoLabel(1, status), snapshots)
            }
        }
    }

    /**
     * Marks many rows PRESENT/ABSENT (or unmarks them when [status] is null)
     * as one undoable step; used by Select mode and Mark visible.
     */
    fun markAttendanceBulk(
        pairs: List<Pair<String, String>>,
        status: AttendanceStatus?,
        note: String? = null
    ) {
        val distinct = pairs.distinct()
        if (distinct.isEmpty()) return
        viewModelScope.launch {
            val snapshots = snapshotAttendance(distinct)
            runCatching {
                if (status == null) repository.unmarkAttendanceBulk(distinct)
                else repository.setAttendanceStatusBulk(distinct, status, note = note)
            }.onSuccess {
                pushAttendanceUndo(AttendanceSession.undoLabel(distinct.size, status), snapshots)
                showMessage(AttendanceSession.bulkConfirmation(distinct.size, status))
            }
        }
    }

    /** Undoes the most recent attendance action (multi-level, newest first). */
    fun undoAttendance() {
        val entry = attendanceUndoStack.removeLastOrNull() ?: return
        _attendanceUndoCount.value = attendanceUndoStack.size
        viewModelScope.launch {
            runCatching { repository.restoreAttendance(entry.second) }
                .onSuccess { showMessage("Undone: ${entry.first}") }
                .onFailure { showMessage("Could not undo.") }
        }
    }

    fun markAllInGathering(personUuids: List<String>, gatheringUuid: String) {
        viewModelScope.launch {
            val pairs = personUuids.map { it to gatheringUuid }
            val snapshots = snapshotAttendance(pairs)
            runCatching { repository.markAllPresentInGathering(personUuids, gatheringUuid) }
                .onSuccess {
                    pushAttendanceUndo(
                        AttendanceSession.undoLabel(personUuids.size, AttendanceStatus.PRESENT),
                        snapshots
                    )
                    showMessage("Everyone marked present.")
                }
        }
    }

    fun clearGathering(gatheringUuid: String) {
        viewModelScope.launch {
            val snapshots = runCatching { repository.snapshotActiveGathering(gatheringUuid) }
                .getOrDefault(emptyList())
            runCatching { repository.clearGathering(gatheringUuid) }
                .onSuccess {
                    pushAttendanceUndo("cleared gathering", snapshots)
                    showMessage("Attendance cleared for this gathering.")
                }
        }
    }

    /** Anonymous walk-in headcount on a gathering (Review & finish stepper). */
    fun setWalkInCount(gatheringUuid: String, count: Int) {
        viewModelScope.launch {
            runCatching { repository.setWalkInCount(gatheringUuid, count) }
        }
    }

    /** Free-form gathering notes from Review & finish. */
    fun setGatheringNotes(gatheringUuid: String, notes: String) {
        viewModelScope.launch {
            runCatching { repository.setGatheringNotes(gatheringUuid, notes) }
        }
    }

    /** Door scan for a specific gathering: marks [token]'s person present (idempotent). */
    fun scanQrInGathering(
        token: String,
        gatheringUuid: String,
        callback: (QrScanResult) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val result = runCatching { repository.scanQrTokenInGathering(token, gatheringUuid) }
                .getOrElse { QrScanResult(ph.jiln.attendance.data.QrScanStatus.UNKNOWN) }
            withContext(Dispatchers.Main) { callback(result) }
        }
    }

    // ---------- Attendance ----------

    fun setPresent(personUuid: String, dateEpochDay: Long, present: Boolean) {
        viewModelScope.launch { repository.setPresent(personUuid, dateEpochDay, present) }
    }

    fun markAllPresent(personUuids: List<String>, dateEpochDay: Long) {
        viewModelScope.launch {
            repository.markAllPresent(personUuids, dateEpochDay)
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

    suspend fun sheetPdfBytes(period: ExportPeriod): ByteArray =
        withContext(Dispatchers.IO) { repository.sheetPdfBytes(period) }

    suspend fun sheetShareFile(period: ExportPeriod): File? =
        runCatching { withContext(Dispatchers.IO) { repository.writeSheetTempFile(period) } }.getOrNull()

    // Last sheet rows per period, so the Sheets section shows its content
    // immediately when returning from the preview (keeping the scroll
    // position instead of clamping to a briefly empty page).
    private val sheetRowsCache = mutableMapOf<ExportPeriod, List<SheetRow>>()

    fun cachedSheetRows(period: ExportPeriod): List<SheetRow>? =
        synchronized(sheetRowsCache) { sheetRowsCache[period] }

    suspend fun loadSheetRows(period: ExportPeriod): List<SheetRow> =
        repository.buildSheetRows(period).also { rows ->
            synchronized(sheetRowsCache) { sheetRowsCache[period] = rows }
        }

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

    /**
     * The state a report page opens with: the filters it was last left with,
     * and dates set to the current period. The Overall report starts fresh
     * (it keeps its own named presets instead).
     */
    fun initialReportState(kind: ReportKind): ReportSetupState {
        if (kind == ReportKind.OVERALL) return ReportSetupState()
        val remembered = synchronized(reportFilters) { reportFilters[kind] } ?: return ReportSetupState()
        return ph.jiln.attendance.data.ReportFilterMemory.withCurrentPeriod(
            remembered, weeklyServiceDay = currentWeeklyServiceDay()
        )
    }

    /** Remembers a report page's filters; its dates are ignored and reopened on the current period. */
    fun rememberReportFilters(kind: ReportKind, state: ReportSetupState) {
        if (kind == ReportKind.OVERALL) return
        val json = synchronized(reportFilters) {
            reportFilters[kind] = ph.jiln.attendance.data.ReportFilterMemory.withCurrentPeriod(
                state, weeklyServiceDay = currentWeeklyServiceDay()
            )
            ph.jiln.attendance.data.ReportFilterMemory.encodeMap(reportFilters)
        }
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.setReportLastFiltersJson(json) }
        }
    }

    suspend fun loadReport(spec: ReportSpec): ReportDocument =
        withContext(Dispatchers.IO) { repository.buildReport(spec) }

    suspend fun loadEventList(gatheringUuid: String): ReportDocument =
        withContext(Dispatchers.IO) { repository.buildEventList(gatheringUuid) }

    suspend fun loadInsights(today: java.time.LocalDate = java.time.LocalDate.now()): ph.jiln.attendance.data.Insights =
        withContext(Dispatchers.IO) { repository.buildInsights(today) }

    fun exportInsightsCsv(onDone: ((String) -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { repository.exportInsightsCsv() } }
                .onSuccess { fileName ->
                    showMessage("Pulse CSV saved: $fileName")
                    onDone?.invoke(fileName)
                }
                .onFailure { error -> showMessage(error.message ?: "Pulse CSV export failed.") }
        }
    }

    /** Builds a packet's pages in memory for the preview (no PDF written yet). */
    suspend fun loadPacket(
        spec: ph.jiln.attendance.report.ReportPacketSpec
    ): ph.jiln.attendance.report.PacketDraft =
        withContext(Dispatchers.IO) { repository.buildPacketDraft(spec) }

    /**
     * Builds and saves a report packet to Exports/Packets. Only the packet
     * preview's Export PDF button calls this.
     */
    fun makePacket(
        spec: ph.jiln.attendance.report.ReportPacketSpec,
        markNudgeWeek: Boolean = true,
        onDone: ((String) -> Unit)? = null
    ) {
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                withContext(Dispatchers.IO) {
                    val fileName = repository.exportPacket(spec)
                    if (markNudgeWeek) {
                        runCatching {
                            repository.settingsRepository.setPacketNudgeWeek(
                                ph.jiln.attendance.report.PacketNudge.weekKey(spec.today)
                            )
                        }
                    }
                    fileName
                }
            }
                .onSuccess { fileName ->
                    _busy.value = false
                    showMessage("Packet saved: $fileName")
                    onDone?.invoke(fileName)
                }
                .onFailure { error ->
                    _busy.value = false
                    showMessage(error.message ?: "Packet export failed.")
                }
        }
    }

    /** Hides this week's packet nudge until next week. */
    fun markPacketNudgeShown(today: java.time.LocalDate = java.time.LocalDate.now()) {
        val week = ph.jiln.attendance.report.PacketNudge.weekKey(today)
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.setPacketNudgeWeek(week) }
        }
    }

    /** Builds a temp packet file for the share sheet; callback runs on main. */
    fun preparePacketShare(
        spec: ph.jiln.attendance.report.ReportPacketSpec,
        callback: (File?, String?, String?) -> Unit
    ) {
        viewModelScope.launch {
            _busy.value = true
            val result = runCatching {
                withContext(Dispatchers.IO) { repository.writePacketTempFile(spec) }
            }
            _busy.value = false
            result.onSuccess { file -> callback(file, null, null) }
                .onFailure { error -> callback(null, null, error.message ?: "Could not prepare packet.") }
        }
    }

    fun setWeeklyAttendanceGoal(goal: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.setWeeklyAttendanceGoal(goal) }
        }
    }

    fun setMonthlyAttendanceGoal(goal: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.setMonthlyAttendanceGoal(goal) }
        }
    }

    fun setRateTargetPercent(target: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.setRateTargetPercent(target) }
        }
    }

    suspend fun loadReportPresets(): List<ph.jiln.attendance.data.ReportPreset> =
        withContext(Dispatchers.IO) { repository.listReportPresets() }

    fun saveReportPreset(
        name: String,
        state: ph.jiln.attendance.report.ReportSetupState,
        kind: ph.jiln.attendance.report.ReportKind = ph.jiln.attendance.report.ReportKind.OVERALL,
        onDone: (() -> Unit)? = null
    ) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { repository.saveReportPreset(name, state, kind) } }
                .onSuccess { showMessage("Report preset saved."); onDone?.invoke() }
                .onFailure { showMessage(it.message ?: "Could not save preset.") }
        }
    }

    fun renameReportPreset(uuid: String, name: String, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { repository.renameReportPreset(uuid, name) } }
                .onSuccess { showMessage("Preset renamed."); onDone?.invoke() }
                .onFailure { showMessage(it.message ?: "Could not rename preset.") }
        }
    }

    fun duplicateReportPreset(uuid: String, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { repository.duplicateReportPreset(uuid) } }
                .onSuccess { onDone?.invoke() }
                .onFailure { showMessage(it.message ?: "Could not duplicate preset.") }
        }
    }

    fun deleteReportPreset(uuid: String, onDone: (() -> Unit)? = null) {
        viewModelScope.launch {
            runCatching { withContext(Dispatchers.IO) { repository.deleteReportPreset(uuid) } }
                .onSuccess { onDone?.invoke() }
        }
    }

    fun exportEventList(
        gatheringUuid: String,
        format: ReportFormat,
        onDone: ((String) -> Unit)? = null
    ) {
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                withContext(Dispatchers.IO) { repository.exportEventList(gatheringUuid, format) }
            }
                .onSuccess { fileName ->
                    _busy.value = false
                    showMessage("Event list saved: $fileName")
                    onDone?.invoke(fileName)
                }
                .onFailure { error ->
                    _busy.value = false
                    showMessage(error.message ?: "Event list export failed.")
                }
        }
    }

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

    // ---------- Members CSV (5.0) ----------

    fun exportMembersCsv(includeRemoved: Boolean = true, onDone: ((String) -> Unit)? = null) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { withContext(Dispatchers.IO) { repository.exportMembersCsv(includeRemoved) } }
                .onSuccess { fileName ->
                    _busy.value = false
                    showMessage("Members exported: $fileName")
                    onDone?.invoke(fileName)
                }
                .onFailure { error ->
                    _busy.value = false
                    showMessage(error.message ?: "Members export failed.")
                }
        }
    }

    /** Reads the picked CSV and builds the import preview; callback runs on main. */
    fun previewMembersImport(uri: Uri, onPlan: (MemberCsv.Plan) -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            val result = runCatching {
                withContext(Dispatchers.IO) {
                    val bytes = getApplication<Application>().contentResolver
                        .openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Could not open the selected file.")
                    if (bytes.size > 5 * 1024 * 1024) {
                        throw IllegalStateException("That file is too big for a members list (over 5 MB).")
                    }
                    repository.planMembersImport(String(bytes, Charsets.UTF_8))
                }
            }
            _busy.value = false
            result
                .onSuccess { onPlan(it) }
                .onFailure { error ->
                    onPlan(
                        MemberCsv.Plan(
                            rows = emptyList(),
                            people = emptyList(),
                            duplicateCount = 0,
                            invalidCount = 0,
                            fatal = error.message ?: "Could not read the file."
                        )
                    )
                }
        }
    }

    fun importMembers(people: List<Person>, onDone: (Int) -> Unit = {}) {
        viewModelScope.launch {
            _busy.value = true
            runCatching { withContext(Dispatchers.IO) { repository.importMembers(people) } }
                .onSuccess { count ->
                    _busy.value = false
                    showMessage(if (count == 1) "1 member imported." else "$count members imported.")
                    onDone(count)
                }
                .onFailure { error ->
                    _busy.value = false
                    showMessage(error.message ?: "Members import failed.")
                    onDone(0)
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

    /** Builds a temp Pulse share card PNG; callback runs on main. */
    fun prepareInsightsCardShare(allowNames: Boolean, callback: (File?, String?) -> Unit) {
        viewModelScope.launch {
            _busy.value = true
            val result = runCatching {
                withContext(Dispatchers.IO) { repository.writeInsightsShareCard(allowNames) }
            }
            _busy.value = false
            result.onSuccess { file -> callback(file, null) }
                .onFailure { error -> callback(null, error.message ?: "Could not make the share card.") }
        }
    }

    fun setShareCardAllowNames(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.setShareCardAllowNames(enabled) }
        }
    }

    // ---------- QR cards / stickers ----------

    suspend fun loadQrMembers(spec: QrExportSpec): List<Person> =
        withContext(Dispatchers.IO) { repository.loadQrMembers(spec) }

    suspend fun loadQrCards(spec: QrExportSpec): List<Pair<Person, String>> =
        withContext(Dispatchers.IO) { repository.loadQrCards(spec) }

    suspend fun primaryTokenFor(personUuid: String): String? =
        withContext(Dispatchers.IO) { repository.primaryTokenForPerson(personUuid) }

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
    // ---------- Care Queue (5.0) ----------

    fun setCareHandledIds(ids: Set<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.setCareHandledIds(ids) }
        }
    }

    fun setCareSnoozedIds(ids: Set<String>) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.setCareSnoozedIds(ids) }
        }
    }

    fun setCareAbsentThreshold(count: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                repository.settingsRepository.setCareAbsentThreshold(count)
                repository.reconcileCareTasks()
            }
        }
    }

    /** Reconciles the durable follow-up tasks with the current attendance. */
    fun reconcileCareTasks() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.reconcileCareTasks() }
        }
    }

    /**
     * Moves a follow-up task to [status] (OPEN / SNOOZED / DONE).
     * Closing records [outcome] as how it was handled.
     */
    fun setCareTaskStatus(
        uuid: String,
        status: ph.jiln.attendance.data.FollowUpStatus,
        outcome: String? = null
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.setCareTaskStatus(uuid, status, outcome) }
        }
    }

    /**
     * Logs a contact attempt. With [closeTask] the task is closed with the
     * summary as its outcome; otherwise it stays open with history attached.
     */
    fun logCareContact(
        personUuid: String,
        taskUuid: String?,
        method: ph.jiln.attendance.data.ContactMethod,
        summary: String,
        nextStep: String = "",
        closeTask: Boolean = true
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                repository.logContact(
                    personUuid = personUuid,
                    taskUuid = taskUuid,
                    method = method,
                    summary = summary,
                    nextStep = nextStep,
                    closeTask = closeTask
                )
            }
        }
    }

    /** Adds a hand-made follow-up task for a person. */
    fun addCareTask(
        personUuid: String,
        note: String,
        dueEpochDay: Long? = null,
        callback: ((Boolean) -> Unit)? = null
    ) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    repository.addCustomCareTask(personUuid, note, dueEpochDay)
                }.isSuccess
            }
            callback?.invoke(ok)
        }
    }

    // ---------- Door scanner (Scanner 2.0) ----------

    fun setDoorSound(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.setDoorSound(enabled) }
        }
    }

    /** Changes the weekly service day (default Sunday); the weekly rhythm follows it. */
    fun setWeeklyServiceDay(day: java.time.DayOfWeek) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.setWeeklyServiceDay(day) }
        }
    }

    /** 5.0 read-only past attendance (on by default). */
    fun setPastAttendanceLock(enabled: Boolean) {
        // Turning the lock back on ends every temporary unlock straight away.
        if (enabled) repository.clearPastAttendanceUnlocks()
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.setPastAttendanceLock(enabled) }
        }
    }

    /** 5.0 temporary unlocks from the Attendance Unlock sheet (in memory only). */
    val attendanceUnlocks: StateFlow<List<ph.jiln.attendance.data.PastAttendance.ScopedUnlock>> =
        repository.attendanceUnlocks

    /** Unlocks past attendance for one scope until Attendance is left or the app closes. */
    fun unlockPastAttendance(scope: ph.jiln.attendance.data.PastAttendance.UnlockScope, anchorEpochDay: Long) {
        repository.unlockPastAttendance(scope, anchorEpochDay)
    }

    /** Ends every temporary unlock now ("Lock again"). */
    fun clearPastAttendanceUnlocks() {
        repository.clearPastAttendanceUnlocks()
    }

    private fun currentWeeklyServiceDay(): java.time.DayOfWeek =
        settings.value?.weeklyServiceDay ?: java.time.DayOfWeek.SUNDAY

    fun setDoorHaptics(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.setDoorHaptics(enabled) }
        }
    }

    fun setDoorTorch(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.setDoorTorch(enabled) }
        }
    }

    // ---------- App lock, privacy and security (Wave 1.7) ----------

    private val _locked = MutableStateFlow(false)
    val locked: StateFlow<Boolean> = _locked
    private var leftForegroundAt: Long? = null

    /**
     * Cold start: lock whenever the app lock is on and a PIN exists. Runs in
     * parallel with settings loading; the root holds the splash until both
     * the settings and this check are ready (see [appLockReady]).
     */
    private val _appLockReady = MutableStateFlow(false)
    val appLockReady: StateFlow<Boolean> = _appLockReady

    init {
        viewModelScope.launch {
            val s = runCatching { repository.settings.first() }.getOrNull()
            if (s != null) {
                // A timed timeout ("After 1 minute" / "After 5 minutes") is
                // measured from the persisted last-active time, so closing the
                // app and opening it again quickly does not ask for the PIN.
                val timed = s.appLockTimeout != LockTimeout.IMMEDIATE &&
                    s.appLockTimeout != LockTimeout.NEVER
                val lastActive = if (timed) {
                    runCatching { repository.settingsRepository.lastAppLockActiveAt() }.getOrNull()
                } else {
                    null
                }
                if (AppLockRules.lockedOnLaunch(
                        s.appLockEnabled,
                        s.hasAppLockPin,
                        s.appLockTimeout,
                        lastActive,
                        System.currentTimeMillis()
                    )
                ) {
                    _locked.value = true
                }
            }
            _appLockReady.value = true
        }
    }

    /** Called when the app goes to the background (MainActivity.onStop). */
    fun onAppBackgrounded() {
        val now = System.currentTimeMillis()
        leftForegroundAt = now
        // Persist the moment as well, so a cold start (process gone) still
        // honours a timed timeout instead of locking immediately.
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.markAppLockActive(now) }
        }
    }

    /** Called when the app returns to the foreground; locks once the timeout has passed. */
    fun onAppForegrounded() {
        val s = settings.value ?: return
        val left = leftForegroundAt
        leftForegroundAt = null
        val now = System.currentTimeMillis()
        if (AppLockRules.shouldLockOnResume(s.appLockEnabled, s.appLockTimeout, left, now)) {
            _locked.value = true
        }
    }

    fun markUnlocked() {
        _locked.value = false
        // Restart the idle timer for timed timeouts (it survives process death).
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.markAppLockActive() }
        }
    }

    fun lockNow() {
        _locked.value = true
    }

    /** Checks the PIN off the main thread (PBKDF2) and unlocks on success. */
    fun unlockWithPin(pin: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { repository.settingsRepository.verifyAppLockPin(pin) }.getOrDefault(false)
            }
            if (ok) markUnlocked()
            withContext(Dispatchers.Main) { onDone(ok) }
        }
    }

    /** Unlocks with the one-time recovery code (no lockout, never a dead end). */
    fun unlockWithRecoveryCode(code: String, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val ok = withContext(Dispatchers.IO) {
                runCatching { repository.settingsRepository.verifyAppLockRecoveryCode(code) }
                    .getOrDefault(false)
            }
            if (ok) markUnlocked()
            withContext(Dispatchers.Main) { onDone(ok) }
        }
    }

    /**
     * Turns the app lock on with a fresh PIN and a one-time recovery code.
     * [onDone] receives the formatted recovery code to show once, or null on
     * failure. Only salted hashes are stored.
     */
    fun enableAppLock(pin: String, timeout: LockTimeout, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            val code = RecoveryCode.generate()
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val sr = repository.settingsRepository
                    sr.setAppLockPin(pin)
                    sr.setAppLockRecoveryCode(code)
                    sr.setAppLockTimeout(timeout)
                    sr.markAppLockActive()
                    sr.setAppLockEnabled(true)
                }.isSuccess
            }
            withContext(Dispatchers.Main) {
                onDone(if (ok) RecoveryCode.format(code) else null)
            }
        }
    }

    /** Replaces the PIN and rotates the recovery code; returns the new formatted code. */
    fun changeAppLockPin(pin: String, onDone: (String?) -> Unit) {
        viewModelScope.launch {
            val code = RecoveryCode.generate()
            val ok = withContext(Dispatchers.IO) {
                runCatching {
                    val sr = repository.settingsRepository
                    sr.setAppLockPin(pin)
                    sr.setAppLockRecoveryCode(code)
                }.isSuccess
            }
            withContext(Dispatchers.Main) {
                onDone(if (ok) RecoveryCode.format(code) else null)
            }
        }
    }

    /** Issues a new one-time recovery code; returns it formatted for display once. */
    fun regenerateRecoveryCode(onDone: (String?) -> Unit) {
        viewModelScope.launch {
            val code = RecoveryCode.generate()
            val ok = withContext(Dispatchers.IO) {
                runCatching { repository.settingsRepository.setAppLockRecoveryCode(code) }.isSuccess
            }
            withContext(Dispatchers.Main) {
                onDone(if (ok) RecoveryCode.format(code) else null)
            }
        }
    }

    /** Turns the lock off and forgets the PIN and recovery code. */
    fun disableAppLock() {
        viewModelScope.launch {
            runCatching { repository.settingsRepository.clearAppLock() }
            _locked.value = false
        }
    }

    fun setAppLockTimeout(timeout: LockTimeout) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.setAppLockTimeout(timeout) }
        }
    }

    fun setPrivacyMode(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.setPrivacyMode(enabled) }
        }
    }

    fun setBlockScreenshots(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.setBlockScreenshots(enabled) }
        }
    }

    /** Undoes one door scan (the mark that scan wrote). [onDone] gets true when removed. */
    fun undoDoorScan(
        personUuid: String,
        gatheringUuid: String,
        checkedInAt: Long,
        onDone: (Boolean) -> Unit
    ) {
        viewModelScope.launch(Dispatchers.IO) {
            val removed = runCatching {
                repository.undoQrCheckIn(personUuid, gatheringUuid, checkedInAt)
            }.getOrDefault(false)
            withContext(Dispatchers.Main) { onDone(removed) }
        }
    }

    /** Retires every active card and reissues one fresh primary card per active member. */
    fun retireAndReissueQrCards(onDone: (ph.jiln.attendance.data.QrReissueSummary?) -> Unit) {
        viewModelScope.launch(Dispatchers.IO) {
            val summary = runCatching { repository.retireAndReissueAllQrTokens() }.getOrNull()
            withContext(Dispatchers.Main) {
                showMessage(
                    if (summary != null) {
                        "New cards issued for ${summary.membersReissued} members. " +
                            "${summary.cardsInvalidated} old cards no longer work."
                    } else {
                        "Could not reissue cards. Please try again."
                    }
                )
                onDone(summary)
            }
        }
    }

    // ---------- Wave 5: appearance (Material You / custom accent) ----------

    fun setUseMaterialYou(enabled: Boolean) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                repository.settingsRepository.setUseMaterialYou(enabled)
                if (enabled) repository.settingsRepository.setCustomAccentSeed(0)
            }
        }
    }

    fun setCustomAccentSeed(seedArgb: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                repository.settingsRepository.setCustomAccentSeed(seedArgb)
                if (seedArgb != 0) repository.settingsRepository.setUseMaterialYou(false)
            }
        }
    }

    // ---------- Wave 5: sample data, language and What's new ----------

    fun startDemoData() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.seedDemoData() }
            withContext(Dispatchers.Main) { showMessage("Sample data added - all tagged DEMO.") }
        }
    }

    fun clearDemoData() {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.clearDemoData() }
            withContext(Dispatchers.Main) { showMessage("Sample data removed.") }
        }
    }

    fun setLanguage(language: ph.jiln.attendance.data.AppLanguage) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching {
                repository.settingsRepository.setLanguageTag(language.tag)
                ph.jiln.attendance.data.Localization.apply(getApplication(), language)
            }
        }
    }

    fun markWhatsNewSeen(versionCode: Int) {
        viewModelScope.launch(Dispatchers.IO) {
            runCatching { repository.settingsRepository.setLastSeenWhatsNew(versionCode) }
        }
    }

    /** First-run "Explore with sample data": DEMO location + data, then enters the app. */
    fun startDemoOnboarding() {
        viewModelScope.launch {
            _busy.value = true
            runCatching {
                withContext(Dispatchers.IO) {
                    repository.seedDemoData()
                    repository.settingsRepository.setOnboardingDone(true)
                }
            }.onFailure { showMessage(it.message ?: "Could not add sample data.") }
            _busy.value = false
        }
    }

    /** Builds the redacted diagnostics ZIP in the cache and hands back the file. */
    fun prepareDiagnosticsShare(callback: (java.io.File?, String?) -> Unit) {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val app = getApplication<Application>()
                    val s = settings.value ?: AppSettings()
                    val p = people.value
                    val g = gatherings.value
                    val a = attendance.value
                    val active = p.count { it.deletedAt == null && !it.isArchived && !it.isGuest && it.mergedIntoUuid == null }
                    val archived = p.count { it.deletedAt == null && it.isArchived }
                    val now = System.currentTimeMillis()
                    val info = ph.jiln.attendance.data.DiagnosticInfo(
                        appVersion = ph.jiln.attendance.BuildConfig.VERSION_NAME,
                        versionCode = ph.jiln.attendance.BuildConfig.VERSION_CODE,
                        deviceModel = (android.os.Build.MANUFACTURER + " " + android.os.Build.MODEL).trim(),
                        androidSdk = android.os.Build.VERSION.SDK_INT,
                        androidRelease = android.os.Build.VERSION.RELEASE ?: "",
                        locationCount = locations.value.size,
                        memberCount = p.size,
                        activeMemberCount = active,
                        archivedMemberCount = archived,
                        gatheringCount = g.size,
                        attendanceRecordCount = a.size,
                        hasBackupFolder = s.hasFolder,
                        backupFolderName = s.folderName,
                        lastBackupFileName = s.lastBackupFileName,
                        lastBackupAt = s.lastBackupAt,
                        appLockEnabled = s.appLockEnabled,
                        recentErrors = ph.jiln.attendance.data.LocalErrorLog.recent()
                    )
                    val dir = java.io.File(app.cacheDir, "shared_reports").apply { mkdirs() }
                    val file = java.io.File(dir, ph.jiln.attendance.data.Diagnostics.fileName(now))
                    file.writeBytes(ph.jiln.attendance.data.Diagnostics.zipBytes(info, now))
                    file
                }
            }
            withContext(Dispatchers.Main) {
                result.fold(
                    onSuccess = { callback(it, null) },
                    onFailure = { callback(null, it.message ?: "Could not prepare diagnostics.") }
                )
            }
        }
    }
}
