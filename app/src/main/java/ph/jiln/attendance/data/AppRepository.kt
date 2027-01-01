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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import org.json.JSONObject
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
import ph.jiln.attendance.report.ReportExtras
import ph.jiln.attendance.report.ReportFormat
import ph.jiln.attendance.report.ReportLocationLabel
import ph.jiln.attendance.report.ReportSpec
import ph.jiln.attendance.report.ReportXlsx
import java.io.File
import java.time.LocalDate
import java.util.concurrent.atomic.AtomicBoolean

/** Outcome of scanning one person's QR code at the door. Scanning never toggles. */
enum class QrScanStatus {
    /** Marked present by this scan. */
    PRESENT,

    /** Already marked present for the selected Sunday; nothing changed. */
    ALREADY_PRESENT,

    /** Token belongs to an archived person; not marked. */
    INACTIVE,

    /** The gathering is dated before today and past attendance is locked; not marked. */
    LOCKED,

    /** Token has passed its expiry time; not marked. */
    EXPIRED,

    /** Token not recognized (unknown, retired by regeneration, or not a JILN code). */
    UNKNOWN
}

data class QrScanResult(
    val status: QrScanStatus,
    val memberName: String? = null,
    val personUuid: String? = null,
    /** When this scan marked present, or the original check-in time if already present. */
    val checkedInAt: Long? = null,
    /** QR or MANUAL when present / already present, otherwise null. */
    val method: String? = null
)

/** Outcome of checking an old card's QR before importing it into a member. */
sealed interface QrImportCheck {
    /** Token can be saved for the chosen member. */
    data class Ready(val token: String, val restoring: Boolean) : QrImportCheck

    /** Token is already this member's active primary code; nothing to do. */
    data class AlreadyCurrent(val token: String) : QrImportCheck

    /** Token belongs to another member and must not be imported. */
    data class Blocked(val ownerName: String) : QrImportCheck

    /** Text is not a valid JILN QR payload. */
    data object Invalid : QrImportCheck
}

/**
 * Phase 1 repository: v3 schema underneath, existing main-church Sunday
 * flows on top. One canonical Sunday gathering per date at Main Church.
 * Existing QR token strings are never altered by normalization; missing
 * tokens are newly generated only for people who have none.
 */
class AppRepository(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val database: JilnDatabase = run {
        // Safety copy must succeed before Room opens/migrates.
        DbSafetyCopier.copyBeforeMigrationIfNeeded(context.applicationContext)
        Room.databaseBuilder(
            context.applicationContext,
            JilnDatabase::class.java,
            DbSafetyCopier.DB_FILE_NAME
        ).addMigrations(
            JilnDatabase.MIGRATION_1_2,
            JilnDatabase.MIGRATION_2_3,
            JilnDatabase.MIGRATION_3_4,
            JilnDatabase.MIGRATION_4_5,
            JilnDatabase.MIGRATION_5_6,
            JilnDatabase.MIGRATION_6_7
        )
            .build()
    }

    val settingsRepository = SettingsRepository(context)
    val backupManager = BackupManager(context)

    /**
     * 5.0 temporary past-attendance unlocks granted from the Attendance Unlock
     * sheet (this gathering / this week / this month). In memory only: leaving
     * the Attendance screen or closing the app re-locks every past gathering.
     */
    private val _attendanceUnlocks = MutableStateFlow<List<PastAttendance.ScopedUnlock>>(emptyList())
    val attendanceUnlocks: StateFlow<List<PastAttendance.ScopedUnlock>> = _attendanceUnlocks.asStateFlow()

    /** Grants a temporary unlock for [scope] anchored at [anchorEpochDay]. */
    fun unlockPastAttendance(scope: PastAttendance.UnlockScope, anchorEpochDay: Long) {
        val unlock = PastAttendance.ScopedUnlock(scope, anchorEpochDay)
        _attendanceUnlocks.value = _attendanceUnlocks.value.filterNot { it == unlock } + unlock
    }

    /** Re-locks every temporary unlock (leaving Attendance, or Lock again). */
    fun clearPastAttendanceUnlocks() {
        _attendanceUnlocks.value = emptyList()
    }

    private val dirty = AtomicBoolean(false)
    private var backupJob: Job? = null
    @Volatile private var cachedDeviceId: String? = null

    val settings: Flow<AppSettings> = settingsRepository.settings

    /** Active (non-tombstoned) people, name-ordered as before. */
    val people: Flow<List<Person>> = database.personDao().observeActive()
        .map { list -> list.filter { it.deletedAt == null } }

    // Back-compat aliases used by existing screens/tests during Phase 1.
    val members: Flow<List<Person>> = people
    val attendance: Flow<List<AttendanceRecord>> = database.attendanceDao().observeActive()
    val gatherings: Flow<List<Gathering>> = database.gatheringDao().observeAll()
        .map { list -> list.filter { it.deletedAt == null } }
    val locations: Flow<List<Location>> = database.locationDao().observeAll()
        .map { list -> list.filter { it.deletedAt == null } }
    val gatheringTypes: Flow<List<GatheringType>> = database.gatheringTypeDao().observeAll()
        .map { list -> list.filter { it.deletedAt == null } }
    val followUpTasks: Flow<List<FollowUpTask>> = database.followUpTaskDao().observeAll()
        .map { list -> list.filter { it.deletedAt == null } }
    val contactLogs: Flow<List<ContactLog>> = database.contactLogDao().observeAll()
        .map { list -> list.filter { it.deletedAt == null } }
    /** Recently deleted people that were not merged into anyone (the Trash). */
    val trashedPeople: Flow<List<Person>> = database.personDao().observeTrashed()
        .map { list -> MemberDirectory.trashed(list) }

    private val startupNormalization: Deferred<Unit> = scope.async {
        runCatching { seedDefaultsIfNeeded() }
        runCatching { normalizeAllPeople() }
        Unit
    }

    suspend fun awaitStartupNormalization() {
        startupNormalization.await()
    }

    // ---------- identity / version helpers ----------

    suspend fun deviceId(): String {
        cachedDeviceId?.let { return it }
        val generated = settingsRepository.ensureDeviceId()
        cachedDeviceId = generated
        return generated
    }

    /**
     * Bumps this device's counter in [currentVector] and returns the new
     * encoded vector plus the counter value used.
     */
    private suspend fun bumpedVector(current: Map<String, Long>): Pair<String, Long> {
        val device = deviceId()
        val base = current[device] ?: 0L
        val next = settingsRepository.bumpLocalCounter(base)
        val updated = current.toMutableMap()
        updated[device] = next
        return VersionVector.encode(updated) to next
    }

    suspend fun seedDefaultsIfNeeded() {
        val now = System.currentTimeMillis()
        database.withTransaction {
            // Locations are created by setup (typed name or restored backup):
            // this phone serves exactly one location.
            if (database.gatheringTypeDao().getAllOnce().isEmpty()) {
                database.gatheringTypeDao().insertAll(GatheringType.defaults(now))
            }
        }
    }

    /** Creates the parent location row for [locationUuid] if it is missing (FK guard). */
    private suspend fun ensureLocationRow(locationUuid: String) {
        if (database.locationDao().getByUuid(locationUuid) == null) {
            database.locationDao().upsert(Location.mainChurch().copy(uuid = locationUuid))
        }
    }

    /** Creates the canonical Sunday gathering for a location/date if it does not exist yet. */
    suspend fun ensureSundayGathering(locationUuid: String, dateEpochDay: Long): Gathering {
        seedDefaultsIfNeeded()
        // The gathering's location is a foreign key: on installs that reached
        // the main UI with no location row (see setup), the fallback uuid has
        // no parent row and the insert used to fail silently — which then
        // made QR scans report "Card not recognized" (the attendance insert
        // failed the gathering FK and the error mapped to UNKNOWN). Create
        // the parent location (renamable in Settings) so this cannot happen.
        ensureLocationRow(locationUuid)
        val canonicalUuid = SyncIds.sundayGatheringUuid(locationUuid, dateEpochDay)
        val existing = database.gatheringDao().getByUuid(canonicalUuid)
        if (existing != null && existing.deletedAt == null) return existing
        val now = System.currentTimeMillis()
        val device = deviceId()
        val (vector, _) = bumpedVector(existing?.versionMap ?: emptyMap())
        val gathering = Gathering(
            uuid = canonicalUuid,
            typeUuid = SyncIds.sundayServiceTypeUuid,
            locationUuid = locationUuid,
            dateEpochDay = dateEpochDay,
            timeMinutes = null,
            title = DateUtils.weeklyServiceTitle(DateUtils.fromEpochDay(dateEpochDay)),
            notes = "",
            createdAt = existing?.createdAt ?: now,
            updatedAt = now,
            updatedByDevice = device,
            versionVector = vector,
            deletedAt = null
        )
        database.gatheringDao().upsert(gathering)
        markDirtyAndScheduleBackup()
        return gathering
    }

    suspend fun mainSundayGathering(dateEpochDay: Long): Gathering {
        val locationUuid = database.locationDao().getAllOnce().firstOrNull()?.uuid
            ?: SyncIds.mainChurchUuid
        return ensureSundayGathering(locationUuid, dateEpochDay)
    }

    // ---------- Phase 2: types, gatherings ----------

    suspend fun saveGatheringType(type: GatheringType): String {
        val now = System.currentTimeMillis()
        val device = deviceId()
        seedDefaultsIfNeeded()
        val existingUuid = type.uuid.takeIf { it.isNotBlank() }
        val existing = existingUuid?.let { database.gatheringTypeDao().getByUuid(it) }
        val (vector, _) = bumpedVector(existing?.versionMap ?: type.versionMap)
        val stored = type.copy(
            uuid = existing?.uuid ?: SyncIds.newUuid(),
            createdAt = existing?.createdAt ?: if (type.createdAt == 0L) now else type.createdAt,
            updatedAt = now,
            updatedByDevice = device,
            versionVector = vector,
            deletedAt = if (existing == null) null else existing.deletedAt
        )
        database.gatheringTypeDao().upsert(stored)
        markDirtyAndScheduleBackup()
        return stored.uuid
    }

    suspend fun deleteGatheringType(typeUuid: String) {
        val existing = database.gatheringTypeDao().getByUuid(typeUuid) ?: return
        val now = System.currentTimeMillis()
        val device = deviceId()
        val (vector, _) = bumpedVector(existing.versionMap)
        database.gatheringTypeDao().upsert(
            existing.copy(deletedAt = now, updatedAt = now, updatedByDevice = device, versionVector = vector)
        )
        markDirtyAndScheduleBackup()
    }

    /**
     * Creates or updates a gathering. For Sunday Service, the first service
     * at a location+date gets the deterministic canonical UUID; additional
     * services are random. Moving a canonical gathering to another
     * location/date frees the old canonical ID (old row is tombstoned under
     * it) and the moved gathering gets a fresh random UUID.
     */
    suspend fun saveGathering(gathering: Gathering): String {
        seedDefaultsIfNeeded()
        ensureLocationRow(gathering.locationUuid)
        val now = System.currentTimeMillis()
        val device = deviceId()
        val type = database.gatheringTypeDao().getByUuid(gathering.typeUuid)
        val isSunday = type?.isSundayService == true
        val existingUuid = gathering.uuid.takeIf { it.isNotBlank() }
        val existing = existingUuid?.let { database.gatheringDao().getByUuid(it) }

        // Rows currently holding the canonical slot for the target date.
        val occupants = database.gatheringDao()
            .getActiveForLocationDate(gathering.locationUuid, gathering.dateEpochDay)
        val canonicalUuid = SyncIds.sundayGatheringUuid(gathering.locationUuid, gathering.dateEpochDay)
        val occupiedByOther = occupants.any { it.uuid == canonicalUuid && it.uuid != existingUuid } ||
            (database.gatheringDao().getByUuid(canonicalUuid)?.deletedAt == null &&
                occupants.any { it.uuid == canonicalUuid })

        val resolvedUuid = if (isSunday) {
            SyncIds.uuidForSundayGathering(
                existingUuid = existing?.uuid,
                existingLocationUuid = existing?.locationUuid,
                existingDateEpochDay = existing?.dateEpochDay,
                locationUuid = gathering.locationUuid,
                dateEpochDay = gathering.dateEpochDay,
                canonicalOccupiedByOther = occupiedByOther
            )
        } else {
            existing?.uuid ?: SyncIds.newUuid()
        }
        val movedFromCanonical = existing != null && isSunday &&
            existing.uuid == SyncIds.sundayGatheringUuid(existing.locationUuid, existing.dateEpochDay) &&
            (existing.locationUuid != gathering.locationUuid || existing.dateEpochDay != gathering.dateEpochDay)

        val (vector, _) = bumpedVector(existing?.versionMap ?: gathering.versionMap)
        database.withTransaction {
            if (movedFromCanonical) {
                // Tombstone the canonical row so the slot is freed and the
                // old ID can never be silently overwritten by the move.
                database.gatheringDao().upsert(
                    existing.copy(
                        deletedAt = now, updatedAt = now,
                        updatedByDevice = device, versionVector = vector
                    )
                )
            }
            database.gatheringDao().upsert(
                gathering.copy(
                    uuid = resolvedUuid,
                    createdAt = if (movedFromCanonical) now else (existing?.createdAt ?: gathering.createdAt.takeIf { it != 0L } ?: now),
                    updatedAt = now,
                    updatedByDevice = device,
                    versionVector = vector,
                    deletedAt = null
                )
            )
        }
        markDirtyAndScheduleBackup()
        return resolvedUuid
    }

    /** Soft-delete a gathering; its attendance rows are tombstoned too. */
    suspend fun deleteGathering(gatheringUuid: String) {
        val existing = database.gatheringDao().getByUuid(gatheringUuid) ?: return
        val now = System.currentTimeMillis()
        val device = deviceId()
        database.withTransaction {
            val (gVector, _) = bumpedVector(existing.versionMap)
            database.gatheringDao().upsert(
                existing.copy(deletedAt = now, updatedAt = now, updatedByDevice = device, versionVector = gVector)
            )
            for (row in database.attendanceDao().getActiveForGathering(gatheringUuid)) {
                val (vector, _) = bumpedVector(row.versionMap)
                database.attendanceDao().upsert(
                    row.copy(updatedAt = now, updatedByDevice = device, versionVector = vector, deletedAt = now)
                )
            }
        }
        markDirtyAndScheduleBackup()
    }

    suspend fun getGathering(gatheringUuid: String): Gathering? =
        database.gatheringDao().getByUuid(gatheringUuid)

    // ---------- People ----------
    // Existing screens call these with Person objects and UUID strings in Phase 1.

    suspend fun normalizeAllPeople(today: LocalDate = LocalDate.now()): Int {
        val device = runCatching { deviceId() }.getOrDefault(LEGACY_DEVICE_ID)
        val all = database.personDao().getActiveOnce()
        if (all.isEmpty()) return 0
        val existingTokens = database.personQrTokenDao().getActiveOnce()
            .groupBy { it.personUuid }
        val (normalized, tokens) = ProfileRules.normalizeCollectionWithTokens(
            people = all,
            today = today,
            existingTokens = existingTokens,
            now = System.currentTimeMillis(),
            deviceId = device
        )
        var changed = 0
        val now = System.currentTimeMillis()
        database.withTransaction {
            // Preserve existing tokens exactly; only insert missing rows.
            val existingTokenStrings = database.personQrTokenDao().getAllOnce().map { it.token }.toSet()
            for (token in tokens) {
                if (token.token !in existingTokenStrings) {
                    database.personQrTokenDao().insert(token)
                }
            }
            for ((before, after) in all.zip(normalized)) {
                if (before != after) {
                    database.personDao().update(after.copy(updatedAt = now))
                    changed++
                }
            }
        }
        if (changed > 0) markDirtyAndScheduleBackup()
        return changed
    }

    /** Back-compat name used during Phase 1. */
    suspend fun normalizeAllMembers(today: LocalDate = LocalDate.now()): Int =
        normalizeAllPeople(today)

    suspend fun addPerson(person: Person): String {
        val now = System.currentTimeMillis()
        val device = deviceId()
        val normalized = ProfileRules.normalize(person, LocalDate.now())
        var stored = normalized.copy(
            uuid = normalized.uuid.ifBlank { SyncIds.newUuid() },
            createdAt = if (normalized.createdAt == 0L) now else normalized.createdAt,
            updatedAt = now,
            updatedByDevice = device,
            versionVector = bumpedVector(normalized.versionMap).first
        )
        // Ensure at least one QR token without touching existing ones.
        val existing = database.personQrTokenDao().getActiveForPerson(stored.uuid)
        database.withTransaction {
            database.personDao().insert(stored)
            if (existing.isEmpty()) {
                database.personQrTokenDao().insert(
                    PersonQrToken(
                        token = QrTokens.generate(),
                        personUuid = stored.uuid,
                        isPrimary = true,
                        createdAt = now,
                        updatedAt = now,
                        updatedByDevice = device,
                        versionVector = VersionVector.encode(mapOf(device to 1L))
                    )
                )
            }
        }
        markDirtyAndScheduleBackup()
        return stored.uuid
    }

    suspend fun updatePerson(person: Person) {
        val now = System.currentTimeMillis()
        val device = deviceId()
        val existing = database.personDao().getByUuid(person.uuid) ?: return
        val normalized = ProfileRules.normalize(person, LocalDate.now())
        val (vector, _) = bumpedVector(existing.versionMap)
        database.personDao().update(
            normalized.copy(
                uuid = existing.uuid,
                createdAt = existing.createdAt,
                updatedAt = now,
                updatedByDevice = device,
                versionVector = vector,
                // Local edits never resurrect a tombstone here; restore/sync
                // handle undelete explicitly in later phases.
                deletedAt = existing.deletedAt,
                mergedIntoUuid = existing.mergedIntoUuid
            )
        )
        // Guarantee a token for people created before tokens existed,
        // preserving any existing token strings.
        if (database.personQrTokenDao().getActiveForPerson(person.uuid).isEmpty()) {
            database.personQrTokenDao().insert(
                PersonQrToken(
                    token = QrTokens.generate(),
                    personUuid = person.uuid,
                    isPrimary = true,
                    createdAt = now,
                    updatedAt = now,
                    updatedByDevice = device,
                    versionVector = VersionVector.encode(mapOf(device to 1L))
                )
            )
        }
        markDirtyAndScheduleBackup()
    }

    suspend fun regenerateQrToken(personUuid: String) {
        val person = database.personDao().getByUuid(personUuid) ?: return
        val now = System.currentTimeMillis()
        val device = deviceId()
        val (vector, _) = bumpedVector(person.versionMap)
        database.withTransaction {
            // Retire every active token for this person (tombstone), then
            // issue one fresh primary token. Old printed cards stop working.
            val active = database.personQrTokenDao().getActiveForPerson(personUuid)
            for (row in active) {
                database.personQrTokenDao().insert(
                    row.copy(deletedAt = now, updatedAt = now, updatedByDevice = device, versionVector = vector)
                )
            }
            database.personQrTokenDao().insert(
                PersonQrToken(
                    token = QrTokens.generate(),
                    personUuid = personUuid,
                    isPrimary = true,
                    createdAt = now,
                    updatedAt = now,
                    updatedByDevice = device,
                    versionVector = vector
                )
            )
            database.personDao().update(
                ProfileRules.normalize(person, LocalDate.now()).copy(
                    updatedAt = now, updatedByDevice = device, versionVector = vector
                )
            )
        }
        markDirtyAndScheduleBackup()
    }

    /**
     * Checks a scanned/imported old card payload before saving it for
     * [personUuid]. Never changes data; the UI asks for confirm first.
     */
    suspend fun checkImportQrToken(personUuid: String, scannedPayload: String): QrImportCheck {
        awaitStartupNormalization()
        val token = QrTokens.tokenFromPayload(scannedPayload) ?: return QrImportCheck.Invalid
        val existing = database.personQrTokenDao().getByToken(token)
            ?: return QrImportCheck.Ready(token, restoring = false)
        if (existing.personUuid != personUuid) {
            val owner = database.personDao().getByUuid(existing.personUuid)
            return QrImportCheck.Blocked(owner?.name ?: "another member")
        }
        if (existing.deletedAt == null && existing.isPrimary) {
            return QrImportCheck.AlreadyCurrent(token)
        }
        return QrImportCheck.Ready(token, restoring = existing.deletedAt != null)
    }

    /**
     * Saves an old card's token for [personUuid] so the printed card works
     * again. The member's current active code keeps working; the imported
     * token becomes primary. Returns false when the token is invalid or
     * belongs to another member.
     */
    suspend fun importQrToken(personUuid: String, rawToken: String): Boolean {
        awaitStartupNormalization()
        val token = QrTokens.validTokenOrNull(rawToken) ?: return false
        val person = database.personDao().getByUuid(personUuid) ?: return false
        val existing = database.personQrTokenDao().getByToken(token)
        if (existing != null && existing.personUuid != personUuid) return false
        val now = System.currentTimeMillis()
        val device = deviceId()
        val (vector, _) = bumpedVector(person.versionMap)
        database.withTransaction {
            // Only one primary token per member: demote the others first.
            val active = database.personQrTokenDao().getActiveForPerson(personUuid)
            for (row in active) {
                if (row.token == token) continue
                if (row.isPrimary) {
                    database.personQrTokenDao().insert(
                        row.copy(
                            isPrimary = false,
                            updatedAt = now,
                            updatedByDevice = device,
                            versionVector = vector
                        )
                    )
                }
            }
            if (existing != null) {
                // Restore this member's retired token (or promote its active one).
                val (rowVector, _) = bumpedVector(existing.versionMap)
                database.personQrTokenDao().insert(
                    existing.copy(
                        isPrimary = true,
                        deletedAt = null,
                        updatedAt = now,
                        updatedByDevice = device,
                        versionVector = rowVector
                    )
                )
            } else {
                database.personQrTokenDao().insert(
                    PersonQrToken(
                        token = token,
                        personUuid = personUuid,
                        isPrimary = true,
                        createdAt = now,
                        updatedAt = now,
                        updatedByDevice = device,
                        versionVector = vector
                    )
                )
            }
            database.personDao().update(
                ProfileRules.normalize(person, LocalDate.now()).copy(
                    updatedAt = now, updatedByDevice = device, versionVector = vector
                )
            )
        }
        markDirtyAndScheduleBackup()
        return true
    }

    suspend fun setArchived(personUuid: String, archived: Boolean) {
        val now = System.currentTimeMillis()
        val device = deviceId()
        val existing = database.personDao().getByUuid(personUuid) ?: return
        val (vector, _) = bumpedVector(existing.versionMap)
        database.personDao().setArchived(
            uuid = personUuid,
            archived = archived,
            archivedAt = if (archived) now else null,
            updatedAt = now,
            updatedByDevice = device,
            versionVector = vector
        )
        markDirtyAndScheduleBackup()
    }

    /** Phase 1 tombstones the person (no hard delete, no attendance cascade). */
    suspend fun deletePerson(personUuid: String) {
        val now = System.currentTimeMillis()
        val device = deviceId()
        val existing = database.personDao().getByUuid(personUuid) ?: return
        val (vector, _) = bumpedVector(existing.versionMap)
        database.personDao().update(
            existing.copy(
                deletedAt = now,
                updatedAt = now,
                updatedByDevice = device,
                versionVector = vector
            )
        )
        markDirtyAndScheduleBackup()
    }

    suspend fun getPerson(personUuid: String): Person? =
        database.personDao().getByUuid(personUuid)

    /** Promotes a GUEST to MEMBER keeping UUID, QR tokens and attendance history. */
    suspend fun promoteGuest(personUuid: String) {
        val existing = database.personDao().getByUuid(personUuid) ?: return
        if (!existing.isGuest) return
        val promoted = existing.copy(status = PersonStatus.MEMBER.name)
        updatePerson(promoted)
    }

    suspend fun findDuplicate(name: String, excludeUuid: String): Person? =
        database.personDao().findDuplicate(name.trim(), excludeUuid)

    // ---------- Attendance (Phase 1: canonical Main Sunday gathering) ----------

    /**
     * 5.0 read-only past attendance: a gathering dated before today is closed
     * while the phone's lock is on (default). Today's gathering stays
     * editable and locks by itself once its day has passed. Every attendance
     * write asks this, so the rule holds even when the UI is bypassed.
     */
    private suspend fun isAttendanceLocked(gathering: Gathering?): Boolean {
        if (gathering == null) return false
        val lockEnabled = settingsRepository.settings.first().pastAttendanceLock
        return PastAttendance.isLocked(
            lockEnabled,
            gathering.dateEpochDay,
            LocalDate.now(),
            _attendanceUnlocks.value
        )
    }

    /** Drops person/gathering pairs that fall on a locked past gathering. */
    private suspend fun withoutLockedGatherings(pairs: List<Pair<String, String>>): List<Pair<String, String>> {
        if (pairs.isEmpty()) return pairs
        val locked = mutableMapOf<String, Boolean>()
        for ((_, gatheringUuid) in pairs) {
            if (!locked.containsKey(gatheringUuid)) {
                locked[gatheringUuid] = isAttendanceLocked(database.gatheringDao().getByUuid(gatheringUuid))
            }
        }
        return pairs.filter { (_, gatheringUuid) -> locked[gatheringUuid] != true }
    }

    suspend fun setPresent(personUuid: String, dateEpochDay: Long, present: Boolean) {
        val gathering = mainSundayGathering(dateEpochDay)
        setAttendanceInGathering(personUuid, gathering.uuid, present)
    }

    suspend fun setAttendanceInGathering(
        personUuid: String,
        gatheringUuid: String,
        present: Boolean
    ) {
        if (present) {
            setAttendanceStatus(personUuid, gatheringUuid, AttendanceStatus.PRESENT)
        } else {
            unmarkAttendance(personUuid, gatheringUuid)
        }
    }

    /**
     * Marks a person PRESENT or ABSENT in a gathering (Attendance 2.0).
     * Both are active rows; the plain toggle's "not marked" is
     * [unmarkAttendance]. Re-marking keeps the old note and creation time.
     */
    suspend fun setAttendanceStatus(
        personUuid: String,
        gatheringUuid: String,
        status: AttendanceStatus,
        note: String? = null,
        method: AttendanceMethod = AttendanceMethod.MANUAL,
        checkedInAt: Long? =
            if (status == AttendanceStatus.PRESENT) System.currentTimeMillis() else null
    ) {
        // Never write attendance for a gathering row that does not exist yet,
        // and never change a locked past gathering (5.0).
        if (isAttendanceLocked(database.gatheringDao().getByUuid(gatheringUuid) ?: return)) return
        writeAttendanceStatus(personUuid, gatheringUuid, status, note, method, checkedInAt)
    }

    /**
     * Writes an attendance row without asking the past-attendance lock. Only
     * the demo seeder uses this: sample attendance for past Sundays is
     * generated data, not an edit of history, and the lock would otherwise
     * drop every demo mark and leave the demo with empty attendance.
     */
    private suspend fun writeAttendanceStatus(
        personUuid: String,
        gatheringUuid: String,
        status: AttendanceStatus,
        note: String? = null,
        method: AttendanceMethod = AttendanceMethod.MANUAL,
        checkedInAt: Long? =
            if (status == AttendanceStatus.PRESENT) System.currentTimeMillis() else null
    ) {
        val now = System.currentTimeMillis()
        val device = deviceId()
        val uuid = SyncIds.attendanceUuid(personUuid, gatheringUuid)
        val existing = database.attendanceDao().getByPersonAndGathering(personUuid, gatheringUuid)
        val (vector, _) = bumpedVector(existing?.versionMap ?: emptyMap())
        database.attendanceDao().upsert(
            AttendanceRecord(
                uuid = existing?.uuid ?: uuid,
                personUuid = personUuid,
                gatheringUuid = gatheringUuid,
                role = AttendanceRole.ATTENDEE.name,
                status = status.name,
                checkedInAt = checkedInAt,
                method = method.name,
                note = note ?: existing?.note,
                createdAt = existing?.createdAt ?: now,
                updatedAt = now,
                updatedByDevice = device,
                versionVector = vector,
                deletedAt = null
            )
        )
        markDirtyAndScheduleBackup()
    }

    /** Back to "not marked": tombstones the row while keeping its history. */
    suspend fun unmarkAttendance(personUuid: String, gatheringUuid: String) {
        if (isAttendanceLocked(database.gatheringDao().getByUuid(gatheringUuid))) return
        val existing = database.attendanceDao().getByPersonAndGathering(personUuid, gatheringUuid) ?: return
        if (existing.deletedAt != null) return
        val now = System.currentTimeMillis()
        val device = deviceId()
        val (vector, _) = bumpedVector(existing.versionMap)
        database.attendanceDao().upsert(
            existing.copy(
                updatedAt = now,
                updatedByDevice = device,
                versionVector = vector,
                deletedAt = now
            )
        )
        markDirtyAndScheduleBackup()
    }

    /**
     * Marks many rows PRESENT/ABSENT in one transaction with one counter
     * bump (Select mode, Mark visible). The existing note is kept unless a
     * [note] is given; existing creation time is kept.
     */
    suspend fun setAttendanceStatusBulk(
        pairs: List<Pair<String, String>>,
        status: AttendanceStatus,
        method: AttendanceMethod = AttendanceMethod.BULK,
        note: String? = null
    ) {
        val distinct = withoutLockedGatherings(pairs.distinct())
        if (distinct.isEmpty()) return
        val now = System.currentTimeMillis()
        val device = deviceId()
        val maxExisting = distinct.mapNotNull { (personUuid, gatheringUuid) ->
            database.attendanceDao().getByPersonAndGathering(personUuid, gatheringUuid)
                ?.versionMap?.get(device)
        }.maxOrNull() ?: 0L
        val batchCounter = settingsRepository.bumpLocalCounter(maxExisting)
        database.withTransaction {
            for ((personUuid, gatheringUuid) in distinct) {
                if (database.gatheringDao().getByUuid(gatheringUuid) == null) continue
                val existing = database.attendanceDao()
                    .getByPersonAndGathering(personUuid, gatheringUuid)
                val vector = VersionVector.encode(
                    BatchVersioning.vectorFor(
                        existing = existing?.versionMap ?: emptyMap(),
                        device = device,
                        counter = batchCounter
                    )
                )
                database.attendanceDao().upsert(
                    AttendanceRecord(
                        uuid = existing?.uuid ?: SyncIds.attendanceUuid(personUuid, gatheringUuid),
                        personUuid = personUuid,
                        gatheringUuid = gatheringUuid,
                        role = AttendanceRole.ATTENDEE.name,
                        status = status.name,
                        checkedInAt = if (status == AttendanceStatus.PRESENT) now else null,
                        method = method.name,
                        note = note ?: existing?.note,
                        createdAt = existing?.createdAt ?: now,
                        updatedAt = now,
                        updatedByDevice = device,
                        versionVector = vector,
                        deletedAt = null
                    )
                )
            }
        }
        markDirtyAndScheduleBackup()
    }

    /** Tombstones many rows in one transaction (Select mode "Unmark"). */
    suspend fun unmarkAttendanceBulk(pairs: List<Pair<String, String>>) {
        val distinct = withoutLockedGatherings(pairs.distinct())
        if (distinct.isEmpty()) return
        val now = System.currentTimeMillis()
        val device = deviceId()
        database.withTransaction {
            for ((personUuid, gatheringUuid) in distinct) {
                val existing = database.attendanceDao()
                    .getByPersonAndGathering(personUuid, gatheringUuid) ?: continue
                if (existing.deletedAt != null) continue
                val (vector, _) = bumpedVector(existing.versionMap)
                database.attendanceDao().upsert(
                    existing.copy(
                        updatedAt = now,
                        updatedByDevice = device,
                        versionVector = vector,
                        deletedAt = now
                    )
                )
            }
        }
        markDirtyAndScheduleBackup()
    }

    /** Stores the free-form notes on a gathering (shown in Review & finish). */
    suspend fun setGatheringNotes(gatheringUuid: String, notes: String) {
        val existing = database.gatheringDao().getByUuid(gatheringUuid) ?: return
        if (isAttendanceLocked(existing)) return
        val clean = notes.trim()
        if (existing.notes == clean) return
        val now = System.currentTimeMillis()
        val device = deviceId()
        val (vector, _) = bumpedVector(existing.versionMap)
        database.gatheringDao().upsert(
            existing.copy(
                notes = clean,
                updatedAt = now,
                updatedByDevice = device,
                versionVector = vector
            )
        )
        markDirtyAndScheduleBackup()
    }

    /** Stores the anonymous walk-in headcount for a gathering. */
    suspend fun setWalkInCount(gatheringUuid: String, count: Int) {
        val existing = database.gatheringDao().getByUuid(gatheringUuid) ?: return
        if (isAttendanceLocked(existing)) return
        val safe = count.coerceAtLeast(0)
        if (existing.walkInCount == safe) return
        val now = System.currentTimeMillis()
        val device = deviceId()
        val (vector, _) = bumpedVector(existing.versionMap)
        database.gatheringDao().upsert(
            existing.copy(
                walkInCount = safe,
                updatedAt = now,
                updatedByDevice = device,
                versionVector = vector
            )
        )
        markDirtyAndScheduleBackup()
    }

    /**
     * The row state before an action, so the session undo can put it back:
     * a null [AttendanceSnapshot.before] means the row did not exist yet.
     */
    suspend fun snapshotAttendance(pairs: List<Pair<String, String>>): List<AttendanceSnapshot> =
        pairs.distinct().map { (personUuid, gatheringUuid) ->
            AttendanceSnapshot(
                personUuid = personUuid,
                gatheringUuid = gatheringUuid,
                before = database.attendanceDao().getByPersonAndGathering(personUuid, gatheringUuid)
            )
        }

    /** Snapshots every active mark in a gathering (before Clear attendance). */
    suspend fun snapshotActiveGathering(gatheringUuid: String): List<AttendanceSnapshot> =
        database.attendanceDao().getActiveForGathering(gatheringUuid).map {
            AttendanceSnapshot(it.personUuid, it.gatheringUuid, it)
        }

    /**
     * Session undo: puts rows back exactly as they were in [snapshots],
     * keeping their old status, method, check-in time and note. Every
     * restored row gets a fresh vector bump so the restore wins over the
     * action being undone (a row that did not exist before is tombstoned).
     */
    suspend fun restoreAttendance(snapshots: List<AttendanceSnapshot>) {
        if (snapshots.isEmpty()) return
        val allowed = withoutLockedGatherings(snapshots.map { it.personUuid to it.gatheringUuid }).toSet()
        val effective = snapshots.filter { (it.personUuid to it.gatheringUuid) in allowed }
        if (effective.isEmpty()) return
        val now = System.currentTimeMillis()
        val device = deviceId()
        database.withTransaction {
            for (snap in effective) {
                val existing = database.attendanceDao()
                    .getByPersonAndGathering(snap.personUuid, snap.gatheringUuid)
                val before = snap.before
                val base = existing ?: before ?: continue
                val (vector, _) = bumpedVector(
                    existing?.versionMap ?: before?.versionMap ?: emptyMap()
                )
                val restored = if (before == null) {
                    base.copy(
                        updatedAt = now,
                        updatedByDevice = device,
                        versionVector = vector,
                        deletedAt = now
                    )
                } else {
                    before.copy(
                        uuid = base.uuid,
                        updatedAt = now,
                        updatedByDevice = device,
                        versionVector = vector
                    )
                }
                database.attendanceDao().upsert(restored)
            }
        }
        markDirtyAndScheduleBackup()
    }

    suspend fun markAllPresent(personUuids: List<String>, dateEpochDay: Long) {
        val gathering = mainSundayGathering(dateEpochDay)
        markAllPresentInGathering(personUuids, gathering.uuid)
    }

    suspend fun markAllPresentInGathering(personUuids: List<String>, gatheringUuid: String) {
        val gathering = database.gatheringDao().getByUuid(gatheringUuid) ?: return
        if (isAttendanceLocked(gathering)) return
        val now = System.currentTimeMillis()
        val device = deviceId()
        // One counter bump for the whole batch instead of one DataStore write
        // per person; each record's vector is derived from that batch value.
        val maxExisting = personUuids.mapNotNull { personUuid ->
            database.attendanceDao().getByPersonAndGathering(personUuid, gatheringUuid)
                ?.versionMap?.get(device)
        }.maxOrNull() ?: 0L
        val batchCounter = settingsRepository.bumpLocalCounter(maxExisting)
        database.withTransaction {
            for (personUuid in personUuids) {
                val existing = database.attendanceDao()
                    .getByPersonAndGathering(personUuid, gatheringUuid)
                val vector = VersionVector.encode(
                    BatchVersioning.vectorFor(
                        existing = existing?.versionMap ?: emptyMap(),
                        device = device,
                        counter = batchCounter
                    )
                )
                database.attendanceDao().upsert(
                    AttendanceRecord(
                        uuid = SyncIds.attendanceUuid(personUuid, gatheringUuid),
                        personUuid = personUuid,
                        gatheringUuid = gatheringUuid,
                        role = AttendanceRole.ATTENDEE.name,
                        status = AttendanceStatus.PRESENT.name,
                        checkedInAt = now,
                        method = AttendanceMethod.BULK.name,
                        note = existing?.note,
                        createdAt = existing?.createdAt ?: now,
                        updatedAt = now,
                        updatedByDevice = device,
                        versionVector = vector,
                        deletedAt = null
                    )
                )
            }
        }
        markDirtyAndScheduleBackup()
    }

    suspend fun scanQrToken(token: String, dateEpochDay: Long): QrScanResult {
        val gathering = mainSundayGathering(dateEpochDay)
        return scanQrTokenInGathering(token, gathering.uuid)
    }

    suspend fun scanQrTokenInGathering(token: String, gatheringUuid: String): QrScanResult {
        awaitStartupNormalization()
        // 5.0: a locked past gathering refuses every card before anything is written.
        val gatheringLocked = isAttendanceLocked(database.gatheringDao().getByUuid(gatheringUuid))
        return database.withTransaction {
            val tokenRow = database.personQrTokenDao().findActiveByToken(token)
            val person = tokenRow?.let { database.personDao().getByUuid(it.personUuid) }
            val existing = person?.let {
                database.attendanceDao().getByPersonAndGathering(it.uuid, gatheringUuid)
            }
            val now = System.currentTimeMillis()
            val status = QrCheckIn.decide(
                tokenFound = tokenRow != null,
                personFound = person != null,
                personInactive = person != null && (person.isArchived || person.deletedAt != null),
                // Anyone who shows up at the door is present now.
                alreadyMarkedActive = existing?.isPresent == true,
                tokenExpired = QrCheckIn.isExpired(tokenRow?.expiresAt, now),
                gatheringLocked = gatheringLocked
            )
            val checkedInAt = when (status) {
                QrScanStatus.PRESENT -> now
                QrScanStatus.ALREADY_PRESENT -> existing?.checkedInAt ?: existing?.updatedAt
                else -> null
            }
            if (status == QrScanStatus.PRESENT && person != null) {
                val device = deviceId()
                val (vector, _) = bumpedVector(existing?.versionMap ?: emptyMap())
                database.attendanceDao().upsert(
                    AttendanceRecord(
                        uuid = SyncIds.attendanceUuid(person.uuid, gatheringUuid),
                        personUuid = person.uuid,
                        gatheringUuid = gatheringUuid,
                        role = AttendanceRole.ATTENDEE.name,
                        status = AttendanceStatus.PRESENT.name,
                        checkedInAt = now,
                        method = AttendanceMethod.QR.name,
                        note = existing?.note,
                        createdAt = existing?.createdAt ?: now,
                        updatedAt = now,
                        updatedByDevice = device,
                        versionVector = vector,
                        deletedAt = null
                    )
                )
            }
            QrScanResult(
                status = status,
                memberName = person?.name,
                personUuid = person?.uuid,
                checkedInAt = checkedInAt,
                method = when (status) {
                    QrScanStatus.PRESENT -> AttendanceMethod.QR.name
                    QrScanStatus.ALREADY_PRESENT -> existing?.method
                    else -> null
                }
            )
        }.also { result ->
            if (result.status == QrScanStatus.PRESENT) markDirtyAndScheduleBackup()
        }
    }

    /**
     * Undoes one door scan: removes the attendance mark only when it is still
     * the QR check-in that scan wrote (same method and time). A mark changed
     * later, or made by hand, is left alone. Returns true when removed.
     */
    suspend fun undoQrCheckIn(personUuid: String, gatheringUuid: String, checkedInAt: Long): Boolean {
        val removed = database.withTransaction {
            val existing = database.attendanceDao()
                .getByPersonAndGathering(personUuid, gatheringUuid) ?: return@withTransaction false
            if (existing.deletedAt != null) return@withTransaction false
            if (existing.method != AttendanceMethod.QR.name || existing.checkedInAt != checkedInAt) {
                return@withTransaction false
            }
            database.attendanceDao().deleteByUuid(existing.uuid)
            true
        }
        if (removed) markDirtyAndScheduleBackup()
        return removed
    }

    /**
     * Emergency action: every active card token is retired and each active
     * member gets one fresh primary token, so every card printed before now
     * stops working. Archived or deleted people are not reissued. Returns how
     * many members got a new card and how many old cards were invalidated.
     */
    suspend fun retireAndReissueAllQrTokens(): QrReissueSummary {
        awaitStartupNormalization()
        val now = System.currentTimeMillis()
        val device = deviceId()
        var reissued = 0
        var invalidated = 0
        database.withTransaction {
            for (row in database.personQrTokenDao().getActiveOnce()) {
                val (vector, _) = bumpedVector(row.versionMap)
                database.personQrTokenDao().insert(
                    row.copy(
                        isPrimary = false,
                        deletedAt = now,
                        updatedAt = now,
                        updatedByDevice = device,
                        versionVector = vector
                    )
                )
                invalidated++
            }
            val activePeople = database.personDao().getActiveOnce()
                .filter { !it.isArchived && it.deletedAt == null }
            for (person in activePeople) {
                val (vector, _) = bumpedVector(person.versionMap)
                database.personQrTokenDao().insert(
                    PersonQrToken(
                        token = QrTokens.generate(),
                        personUuid = person.uuid,
                        isPrimary = true,
                        createdAt = now,
                        updatedAt = now,
                        updatedByDevice = device,
                        versionVector = vector
                    )
                )
                database.personDao().update(
                    person.copy(updatedAt = now, updatedByDevice = device, versionVector = vector)
                )
                reissued++
            }
        }
        markDirtyAndScheduleBackup()
        return QrReissueSummary(membersReissued = reissued, cardsInvalidated = invalidated)
    }

    suspend fun clearDate(dateEpochDay: Long) {
        val locationUuid = database.locationDao().getAllOnce().firstOrNull()?.uuid
            ?: SyncIds.mainChurchUuid
        val gathering = database.gatheringDao()
            .getByUuid(SyncIds.sundayGatheringUuid(locationUuid, dateEpochDay))
            ?: return
        clearGathering(gathering.uuid)
    }

    /** Tombstones every active attendance row in this gathering. */
    suspend fun clearGathering(gatheringUuid: String) {
        if (isAttendanceLocked(database.gatheringDao().getByUuid(gatheringUuid))) return
        val now = System.currentTimeMillis()
        val device = deviceId()
        database.withTransaction {
            for (row in database.attendanceDao().getActiveForGathering(gatheringUuid)) {
                val (vector, _) = bumpedVector(row.versionMap)
                database.attendanceDao().upsert(
                    row.copy(updatedAt = now, updatedByDevice = device, versionVector = vector, deletedAt = now)
                )
            }
        }
        markDirtyAndScheduleBackup()
    }

    // ---------- Duplicate review, Merge 2.0 and Trash (Member 360) ----------

    suspend fun duplicateCandidates(): List<Pair<Person, Person>> =
        DuplicateDetection.candidates(database.personDao().getActiveOnce())

    /** Merge records kept on this phone, newest first (never in backups). */
    suspend fun mergeAudits(): List<MergeAudit> = settingsRepository.mergeAudits()

    private fun parseAttendanceJson(json: String): AttendanceRecord? =
        runCatching { MergeModel.attendanceFromJson(JSONObject(json)) }.getOrNull()

    /**
     * Merge 2.0: combines a confirmed duplicate into [survivorUuid]. The
     * survivor's fields follow [choice] (default: keep the survivor's values
     * and fill blanks from the duplicate); QR tokens and care records move to
     * the survivor; attendance is unioned into canonical survivor rows; the
     * duplicate is tombstoned with mergedIntoUuid so later imports or restores
     * using the old id are redirected. A [MergeAudit] with an undo snapshot is
     * kept locally for the grace period. Returns the audit id, or null when
     * the merge could not run (same person, missing or deleted rows).
     */
    suspend fun combinePeople(
        survivorUuid: String,
        duplicateUuid: String,
        choice: MergeChoice? = null,
        now: Long = System.currentTimeMillis()
    ): String? {
        if (survivorUuid == duplicateUuid) return null
        val survivor = database.personDao().getByUuid(survivorUuid) ?: return null
        val duplicate = database.personDao().getByUuid(duplicateUuid) ?: return null
        if (survivor.deletedAt != null || duplicate.deletedAt != null) return null
        val device = deviceId()
        val effectiveChoice = choice ?: MergeModel.suggestedChoice(survivor, duplicate)

        // Snapshots for Undo, taken before anything changes.
        val dupTokens = database.personQrTokenDao().getAllOnce().filter { it.personUuid == duplicateUuid }
        val allAttendance = database.attendanceDao().getAllOnce()
        val dupAttendance = allAttendance.filter { it.personUuid == duplicateUuid }
        val survivorPriorAttendance = allAttendance.filter { it.personUuid == survivorUuid }
        val dupTasks = database.followUpTaskDao().getAllOnce().filter { it.personUuid == duplicateUuid }
        val dupLogs = database.contactLogDao().getAllOnce().filter { it.personUuid == duplicateUuid }

        val createdAttendanceUuids = mutableListOf<String>()
        database.withTransaction {
            // QR tokens -> survivor (keep both cards working).
            for (t in dupTokens) {
                val (vv, _) = bumpedVector(t.versionMap)
                database.personQrTokenDao().insert(
                    t.copy(
                        personUuid = survivorUuid,
                        updatedAt = now,
                        updatedByDevice = device,
                        versionVector = vv
                    )
                )
            }
            // Attendance -> canonical survivor+gathering rows.
            for (row in dupAttendance) {
                val newUuid = SyncIds.attendanceUuid(survivorUuid, row.gatheringUuid)
                val existing = database.attendanceDao()
                    .getByPersonAndGathering(survivorUuid, row.gatheringUuid)
                if (existing == null) {
                    val (vv, _) = bumpedVector(row.versionMap)
                    database.attendanceDao().upsert(
                        row.copy(
                            uuid = newUuid, personUuid = survivorUuid,
                            updatedAt = now, updatedByDevice = device, versionVector = vv
                        )
                    )
                    createdAttendanceUuids += newUuid
                } else {
                    val same = existing.deletedAt == row.deletedAt
                    val existingMeta = VersionedMeta(
                        existing.versionMap, existing.updatedAt, existing.updatedByDevice, existing.deletedAt
                    )
                    val rowMeta = VersionedMeta(
                        row.versionMap, row.updatedAt, row.updatedByDevice, row.deletedAt
                    )
                    val res = VersionMerge.decide(existingMeta, rowMeta, same, now)
                    val winnerDeleted = if (res.chooseIncoming) row.deletedAt else existing.deletedAt
                    // Attendance 2.0: the winning row also brings its status,
                    // method, check-in time and note along.
                    val winner = if (res.chooseIncoming) row else existing
                    database.attendanceDao().upsert(
                        existing.copy(
                            status = winner.status,
                            checkedInAt = winner.checkedInAt,
                            method = winner.method,
                            note = winner.note,
                            deletedAt = winnerDeleted,
                            updatedAt = now,
                            updatedByDevice = device,
                            versionVector = VersionVector.encode(res.joinedVersionVector)
                        )
                    )
                }
                if (row.uuid != newUuid) database.attendanceDao().deleteByUuid(row.uuid)
            }
            // Care records follow the person so follow-ups and contact history stay attached.
            for (task in dupTasks) {
                val (vv, _) = bumpedVector(task.versionMap)
                database.followUpTaskDao().upsert(
                    task.copy(
                        personUuid = survivorUuid,
                        updatedAt = now,
                        updatedByDevice = device,
                        versionVector = vv
                    )
                )
            }
            for (log in dupLogs) {
                val (vv, _) = bumpedVector(log.versionMap)
                database.contactLogDao().upsert(
                    log.copy(
                        personUuid = survivorUuid,
                        updatedAt = now,
                        updatedByDevice = device,
                        versionVector = vv
                    )
                )
            }
            // The survivor's own fields, chosen side by side.
            val (survivorVv, _) = bumpedVector(survivor.versionMap)
            database.personDao().update(
                MergeModel.mergePerson(survivor, duplicate, effectiveChoice, now, device, survivorVv)
            )
            // Tombstone duplicate with redirect alias.
            val (dupVv, _) = bumpedVector(duplicate.versionMap)
            database.personDao().update(
                duplicate.copy(
                    deletedAt = now,
                    mergedIntoUuid = survivorUuid,
                    updatedAt = now,
                    updatedByDevice = device,
                    versionVector = dupVv
                )
            )
        }

        val payload = MergeUndoPayload(
            duplicatePersonJson = MergeModel.personToJson(duplicate).toString(),
            survivorPriorJson = MergeModel.personToJson(survivor).toString(),
            movedTokenUuids = dupTokens.map { it.token },
            dupAttendanceJson = dupAttendance.map { MergeModel.attendanceToJson(it).toString() },
            survivorPriorAttendanceJson = survivorPriorAttendance.map { MergeModel.attendanceToJson(it).toString() },
            createdAttendanceUuids = createdAttendanceUuids,
            movedTaskUuids = dupTasks.map { it.uuid },
            movedLogUuids = dupLogs.map { it.uuid }
        )
        val audit = MergeAudit(
            uuid = java.util.UUID.randomUUID().toString(),
            survivorUuid = survivorUuid,
            duplicateUuid = duplicateUuid,
            survivorName = survivor.name,
            duplicateName = duplicate.name,
            mergedAt = now,
            mergedByDevice = device,
            undoPayload = payload.toJson().toString()
        )
        val audits = (listOf(audit) + settingsRepository.mergeAudits()).take(MergeModel.AUDIT_LIMIT)
        settingsRepository.saveMergeAudits(audits)
        markDirtyAndScheduleBackup()
        return audit.uuid
    }

    /**
     * Undoes a merge inside its grace period: the duplicate comes back as a
     * separate person, the survivor returns to its pre-merge fields and both
     * get their own attendance, QR tokens and care records back (vectors
     * bumped). Returns true when the undo ran.
     */
    suspend fun undoMerge(auditUuid: String, now: Long = System.currentTimeMillis()): Boolean {
        val audits = settingsRepository.mergeAudits()
        val audit = audits.firstOrNull { it.uuid == auditUuid } ?: return false
        if (!audit.canUndo(now)) return false
        val payload = audit.undoPayload?.let { MergeUndoPayload.fromJson(it) } ?: return false
        val duplicate = runCatching {
            MergeModel.personFromJson(JSONObject(payload.duplicatePersonJson))
        }.getOrNull() ?: return false
        val survivorPrior = runCatching {
            MergeModel.personFromJson(JSONObject(payload.survivorPriorJson))
        }.getOrNull() ?: return false
        val dupAttendance = payload.dupAttendanceJson.mapNotNull { parseAttendanceJson(it) }
        val survivorPriorAttendance = payload.survivorPriorAttendanceJson.mapNotNull { parseAttendanceJson(it) }
        val device = deviceId()
        database.withTransaction {
            // Attendance: each person gets their own rows back exactly as they were.
            database.attendanceDao().deleteForPerson(audit.survivorUuid)
            for (row in survivorPriorAttendance) database.attendanceDao().upsert(row)
            database.attendanceDao().deleteForPerson(audit.duplicateUuid)
            for (row in dupAttendance) database.attendanceDao().upsert(row)
            // Tokens that moved go back to the duplicate.
            val tokenKeys = payload.movedTokenUuids.toSet()
            if (tokenKeys.isNotEmpty()) {
                for (t in database.personQrTokenDao().getAllOnce()) {
                    if (t.personUuid == audit.survivorUuid && t.token in tokenKeys) {
                        val (vv, _) = bumpedVector(t.versionMap)
                        database.personQrTokenDao().insert(
                            t.copy(
                                personUuid = audit.duplicateUuid,
                                updatedAt = now,
                                updatedByDevice = device,
                                versionVector = vv
                            )
                        )
                    }
                }
            }
            // Care records move back with the duplicate.
            val taskKeys = payload.movedTaskUuids.toSet()
            if (taskKeys.isNotEmpty()) {
                for (task in database.followUpTaskDao().getAllOnce()) {
                    if (task.personUuid == audit.survivorUuid && task.uuid in taskKeys) {
                        val (vv, _) = bumpedVector(task.versionMap)
                        database.followUpTaskDao().upsert(
                            task.copy(
                                personUuid = audit.duplicateUuid,
                                updatedAt = now,
                                updatedByDevice = device,
                                versionVector = vv
                            )
                        )
                    }
                }
            }
            val logKeys = payload.movedLogUuids.toSet()
            if (logKeys.isNotEmpty()) {
                for (log in database.contactLogDao().getAllOnce()) {
                    if (log.personUuid == audit.survivorUuid && log.uuid in logKeys) {
                        val (vv, _) = bumpedVector(log.versionMap)
                        database.contactLogDao().upsert(
                            log.copy(
                                personUuid = audit.duplicateUuid,
                                updatedAt = now,
                                updatedByDevice = device,
                                versionVector = vv
                            )
                        )
                    }
                }
            }
            // Both person rows return to their earlier shape (vectors bumped),
            // unless the survivor was itself trashed after the merge.
            val currentSurvivor = database.personDao().getByUuid(audit.survivorUuid)
            val (survVv, _) = bumpedVector(survivorPrior.versionMap)
            database.personDao().insert(
                survivorPrior.copy(
                    updatedAt = now,
                    updatedByDevice = device,
                    versionVector = survVv,
                    deletedAt = currentSurvivor?.deletedAt ?: survivorPrior.deletedAt,
                    mergedIntoUuid = currentSurvivor?.mergedIntoUuid ?: survivorPrior.mergedIntoUuid
                )
            )
            val (dupVv, _) = bumpedVector(duplicate.versionMap)
            database.personDao().insert(
                duplicate.copy(
                    deletedAt = null,
                    mergedIntoUuid = null,
                    updatedAt = now,
                    updatedByDevice = device,
                    versionVector = dupVv
                )
            )
        }
        settingsRepository.saveMergeAudits(
            audits.map { if (it.uuid == auditUuid) it.copy(undoneAt = now, undoPayload = null) else it }
        )
        markDirtyAndScheduleBackup()
        return true
    }

    /**
     * Restores a soft-deleted (trashed) person, vector-bumped so it wins on
     * sync. Merged aliases are never restored — use Undo merge for those.
     */
    suspend fun restorePerson(personUuid: String): Boolean {
        val existing = database.personDao().getByUuid(personUuid) ?: return false
        if (existing.deletedAt == null || existing.mergedIntoUuid != null) return false
        val now = System.currentTimeMillis()
        val (vector, _) = bumpedVector(existing.versionMap)
        database.personDao().update(
            existing.copy(
                deletedAt = null,
                updatedAt = now,
                updatedByDevice = deviceId(),
                versionVector = vector
            )
        )
        markDirtyAndScheduleBackup()
        return true
    }

    /** How many attendance records a person still has; the Remove forever warning says so. */
    suspend fun attendanceRecordCount(personUuid: String): Int =
        database.attendanceDao().getActiveForPerson(personUuid).size

    /**
     * Permanently removes a trashed person together with their own attendance,
     * QR tokens and care records. Irreversible; the UI asks for a typed
     * confirmation first. Merged aliases are left for Undo merge.
     */
    suspend fun removePersonForever(personUuid: String): Boolean {
        val existing = database.personDao().getByUuid(personUuid) ?: return false
        if (existing.deletedAt == null || existing.mergedIntoUuid != null) return false
        database.withTransaction {
            database.attendanceDao().deleteForPerson(personUuid)
            database.personQrTokenDao().deleteForPerson(personUuid)
            database.followUpTaskDao().deleteForPerson(personUuid)
            database.contactLogDao().deleteForPerson(personUuid)
            database.personDao().deleteByUuid(personUuid)
        }
        markDirtyAndScheduleBackup()
        return true
    }

    /**
     * Permanently removes every trashed person (not merged aliases) together
     * with their own records. Returns how many were removed.
     */
    suspend fun emptyTrash(): Int {
        val trashed = database.personDao().getAllOnce()
            .filter { it.deletedAt != null && it.mergedIntoUuid == null }
        if (trashed.isEmpty()) return 0
        database.withTransaction {
            for (person in trashed) {
                database.attendanceDao().deleteForPerson(person.uuid)
                database.personQrTokenDao().deleteForPerson(person.uuid)
                database.followUpTaskDao().deleteForPerson(person.uuid)
                database.contactLogDao().deleteForPerson(person.uuid)
                database.personDao().deleteByUuid(person.uuid)
            }
        }
        markDirtyAndScheduleBackup()
        return trashed.size
    }

    // ---------- First-run setup / this phone's location ----------

    /**
     * Creates this phone's single location from a typed name and finishes
     * setup. If a location already exists (e.g. old data), it is renamed.
     */
    suspend fun setupWithLocationName(rawName: String): String {
        val stored = storeLocationName(rawName)
        settingsRepository.setOnboardingDone(true)
        return stored.uuid
    }

    /**
     * Creates this phone's location with [rawName], or renames the existing
     * active one. Creating when none exists makes Settings rename a working
     * recovery path for installs that reached the main UI with no location.
     */
    private suspend fun storeLocationName(rawName: String): Location {
        val name = SetupRules.normalizeLocationName(rawName)
        val now = System.currentTimeMillis()
        val device = deviceId()
        val all = database.locationDao().getAllOnce()
        val existing = all.firstOrNull { it.deletedAt == null } ?: all.firstOrNull()
        val stored = if (existing == null) {
            Location(
                uuid = SyncIds.mainChurchUuid,
                name = name,
                isMainChurch = true,
                sortOrder = 0,
                createdAt = now,
                updatedAt = now,
                updatedByDevice = device,
                versionVector = VersionVector.encode(mapOf(device to 1L))
            )
        } else {
            val (vector, _) = bumpedVector(existing.versionMap)
            existing.copy(
                name = name,
                isMainChurch = true,
                deletedAt = null,
                updatedAt = now,
                updatedByDevice = device,
                versionVector = vector
            )
        }
        database.locationDao().upsert(stored)
        return stored
    }

    /** Reads a backup's summary and its active location names without changing anything. */
    suspend fun inspectBackup(uri: Uri, password: String? = null): Pair<BackupSummary, List<String>> {
        val raw = backupManager.readBackupFile(uri)
        val text = decryptBackupText(raw, password ?: settingsRepository.settings.first().backupPassword)
        val summary = backupManager.summarize(text)
        val names = backupManager.parseBackup(text).locations
            .filter { it.deletedAt == null }
            .map { it.name }
        return summary to names
    }

    /** True when the file is a password-encrypted backup. */
    suspend fun backupIsEncrypted(uri: Uri): Boolean =
        runCatching { BackupCrypto.isEncrypted(backupManager.readBackupFile(uri)) }.getOrDefault(false)

    /**
     * Decrypts an encrypted backup with [password] (or returns plain text
     * unchanged). A missing password for an encrypted file, or a wrong one,
     * throws a [BackupException] with a user-facing message.
     */
    private fun decryptBackupText(raw: String, password: String?): String {
        if (!BackupCrypto.isEncrypted(raw)) return raw
        if (password.isNullOrEmpty()) {
            throw BackupException("This backup is password-protected. Enter its password to continue.")
        }
        return BackupCrypto.decrypt(raw, password)
    }

    /** Display name of a backup document URI, for protecting it by name during retention. */
    private fun backupFileNameOf(uri: Uri): String? =
        runCatching {
            androidx.documentfile.provider.DocumentFile.fromSingleUri(context, uri)?.name
        }.getOrNull()?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':')?.takeIf { it.isNotBlank() }

    /**
     * Restores a backup during first-run setup and finishes setup. With an
     * encrypted backup [password] is required; a wrong password or an invalid
     * file throws before any data is changed. Returns true when this phone
     * had no backup password and the restored file's password was kept.
     */
    suspend fun setupFromBackup(uri: Uri, password: String? = null): Boolean {
        val passwordKept = restoreFromUri(uri, password)
        settingsRepository.setOnboardingDone(true)
        return passwordKept
    }

    /** Renames this phone's location (the only one), creating it if missing. */
    suspend fun renameLocation(rawName: String) {
        storeLocationName(rawName)
        settingsRepository.setOnboardingDone(true)
        markDirtyAndScheduleBackup()
    }

    // ---------- Backup ----------

    private fun markDirtyAndScheduleBackup() {
        dirty.set(true)
        scheduleAutoBackup()
    }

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
        runCatching { writeBackupNow(requireData = true) }
    }

    suspend fun checkScheduledBackup() {
        runAutoBackup()
    }

    suspend fun pruneToRetention() {
        val current = settingsRepository.settings.first()
        val folderUri = current.folderUriString ?: return
        val tree = FolderAccess.tree(context, folderUri) ?: return
        val backupsDir = FolderAccess.childDirectory(context, tree, BackupManager.BACKUPS_DIR)
        FolderAccess.pruneOldBackups(context, backupsDir, keep = current.keepBackups)
    }

    suspend fun snapshotPayload(): BackupPayload {
        return BackupPayload(
            version = BackupManager.CURRENT_VERSION,
            locations = database.locationDao().getAllOnce(),
            gatheringTypes = database.gatheringTypeDao().getAllOnce(),
            people = database.personDao().getAllOnce(),
            qrTokens = database.personQrTokenDao().getAllOnce(),
            gatherings = database.gatheringDao().getAllOnce(),
            attendance = database.attendanceDao().getAllOnce(),
            followUpTasks = database.followUpTaskDao().getAllOnce(),
            contactLogs = database.contactLogDao().getAllOnce()
        )
    }

    /**
     * Writes a backup of the current snapshot. With [requireData], an empty
     * snapshot (no members/gatherings/attendance yet) writes nothing and
     * returns null instead of creating an indistinguishable empty file.
     */
    suspend fun writeBackupNow(
        requireData: Boolean = false,
        protectNames: Set<String> = emptySet()
    ): String? {
        val payload = snapshotPayload()
        if (requireData && !payload.hasAnyData()) return null
        val current = settingsRepository.settings.first()
        val folderUri = current.folderUriString
            ?: throw BackupException("No backup folder selected yet. Choose a folder in Settings.")
        val fileName = backupManager.writeBackupToTree(
            folderUri, payload, keep = current.keepBackups, settings = current,
            password = current.backupPassword, protectNames = protectNames
        )
        dirty.set(false)
        settingsRepository.recordBackup(System.currentTimeMillis(), fileName)
        return fileName
    }

    /** Copies the newest backup file into the shareable cache folder and returns it. */
    suspend fun writeLatestBackupTempFile(): File {
        val folderUri = settingsRepository.settings.first().folderUriString
            ?: throw BackupException("No backup folder selected yet. Choose a folder in Settings.")
        val latest = backupsInFolderBlocking(folderUri).firstOrNull()
            ?: throw BackupException("No backup found in the folder yet. Tap Back up now first.")
        val raw = backupManager.readBackupFile(latest.uri)
        val dir = File(context.cacheDir, "shared_reports")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, latest.name)
        file.writeText(raw)
        return file
    }

    suspend fun backupsInFolderBlocking(folderUriString: String): List<BackupFileInfo> {
        val tree = FolderAccess.tree(context, folderUriString) ?: return emptyList()
        val backupsDir = FolderAccess.childDirectory(context, tree, BackupManager.BACKUPS_DIR)
        val fromBackups = FolderAccess.listBackups(context, backupsDir)
        val fromRoot = if (backupsDir.uri == tree.uri) emptyList()
            else FolderAccess.listBackups(context, tree)
        val files = (fromBackups + fromRoot).distinctBy { it.uri }
        return BackupRetention.newestFirst(files, { it.name }, { it.lastModified })
    }

    /** Whether the saved folder can still be read/written (for the Settings banner). */
    suspend fun folderAccessState(): FolderAccessState {
        val uri = settingsRepository.settings.first().folderUriString
            ?: return FolderAccessState.NO_FOLDER
        return kotlinx.coroutines.withContext(Dispatchers.IO) {
            if (FolderAccess.tree(context, uri) != null) FolderAccessState.OK
            else FolderAccessState.LOST
        }
    }

    fun flushBackupOnStop() {
        if (!dirty.get()) return
        scope.launch { runAutoBackup() }
    }

    // ---------- Restore ----------

    suspend fun readBackupText(uri: Uri): String = backupManager.readBackupFile(uri)

    suspend fun summarizeBackup(uri: Uri, password: String? = null): BackupSummary {
        val raw = backupManager.readBackupFile(uri)
        val text = decryptBackupText(raw, password ?: settingsRepository.settings.first().backupPassword)
        return backupManager.summarize(text)
    }

    /**
     * Replaces all current data with the backup contents. A safety backup of
     * the current data is written first when a folder is available.
     * Device identity and settings that are not in the backup stay local.
     *
     * Password carry-over: after a successful restore of an encrypted backup,
     * if this phone had no backup password yet, the password just entered is
     * saved (Keystore-protected) and used for all new backups, including
     * automatic ones. If this phone already has a password it is kept, even
     * when the imported file used another one. An unencrypted backup never
     * touches the saved password. A wrong password or a failed restore throws
     * before anything — data or password — is changed.
     *
     * Returns true when the restored file's password was kept on this phone.
     */
    suspend fun restoreFromUri(uri: Uri, password: String? = null): Boolean {
        val current = settingsRepository.settings.first()
        val raw = backupManager.readBackupFile(uri)
        val wasEncrypted = BackupCrypto.isEncrypted(raw)
        val effectivePassword = password ?: current.backupPassword
        // A wrong password throws here, before any data or password change.
        val text = decryptBackupText(raw, effectivePassword)
        val payload = backupManager.parseBackup(text)
        // One location per phone: refuse a multi-location backup before any change.
        SetupRules.backupLocationError(
            payload.locations.filter { it.deletedAt == null }.map { it.name }
        )?.let { throw BackupException(it) }
        if (current.hasFolder && snapshotPayload().hasAnyData()) {
            // Safety backup is mandatory here when there is data to protect:
            // fail restore if it cannot be written, rather than silently
            // proceeding without one. An empty current database (fresh
            // setup restore) needs no safety copy — writing one only
            // creates an empty file that looks like a real backup. The file
            // being restored is protected from retention so a safety backup
            // can never delete it.
            writeBackupNow(protectNames = setOfNotNull(backupFileNameOf(uri)))
        }

        // Normalize profiles (existing valid tokens are kept verbatim).
        val existingByPerson = payload.qrTokens
            .filter { it.deletedAt == null }
            .groupBy { it.personUuid }
        val device = deviceId()
        val (normalizedPeople, normalizedTokens) = ProfileRules.normalizeCollectionWithTokens(
            people = payload.people,
            today = LocalDate.now(),
            existingTokens = existingByPerson,
            now = System.currentTimeMillis(),
            deviceId = device
        )
        // Retain tombstoned token rows too so revocations survive restore.
        val tombstonedTokens = payload.qrTokens.filter { it.deletedAt != null }
        val finalTokens = (normalizedTokens + tombstonedTokens).distinctBy { it.token }

        database.withTransaction {
            database.attendanceDao().deleteAll()
            database.personQrTokenDao().deleteAll()
            database.gatheringDao().deleteAll()
            database.personDao().deleteAll()
            database.gatheringTypeDao().deleteAll()
            database.locationDao().deleteAll()
            database.locationDao().insertAll(payload.locations.ifEmpty { listOf(Location.mainChurch()) })
            database.gatheringTypeDao().insertAll(
                payload.gatheringTypes.ifEmpty { GatheringType.defaults() }
            )
            database.personDao().insertAll(normalizedPeople)
            database.personQrTokenDao().insertAll(finalTokens)
            database.gatheringDao().insertAll(payload.gatherings)
            database.attendanceDao().insertAll(payload.attendance)
            // Care Queue (schema v6). The payload's tasks are written verbatim
            // so closed tasks and contact history survive the restore.
            database.followUpTaskDao().deleteAll()
            database.contactLogDao().deleteAll()
            database.followUpTaskDao().insertAll(payload.followUpTasks)
            database.contactLogDao().insertAll(payload.contactLogs)
        }
        payload.settings?.let { settingsRepository.applyBackupSettings(it) }

        // Keep the local counter ahead of anything restored for this device.
        val maxOwn = payload.people.flatMap { it.versionMap.entries }
            .filter { it.key == device }.maxOfOrNull { it.value } ?: 0L
        settingsRepository.raiseLocalCounter(maxOwn)

        // Carry the backup's password over — only now, after the restore has
        // fully succeeded, and only when this phone had none before.
        var passwordKept = false
        if (wasEncrypted && !effectivePassword.isNullOrEmpty() && current.backupPassword.isNullOrEmpty()) {
            passwordKept = runCatching { settingsRepository.setBackupPassword(effectivePassword) }.isSuccess
        }

        dirty.set(true)
        scheduleAutoBackup()
        return passwordKept
    }

    // ---------- Export helpers (Phase 5: location/event scoping) ----------

    /**
     * Builds legacy (date-only) inputs from this phone's location.
     * Guests are included for Sunday sheets/reports unless [includeGuests] is false.
     */
    private suspend fun legacyData(
        sundayOnly: Boolean = true,
        gatheringUuid: String? = null,
        includeGuests: Boolean = true,
        includeRemoved: Boolean = false
    ): Pair<List<Person>, List<LegacyAttendance>> {
        seedDefaultsIfNeeded()
        val loc = database.locationDao().getAllOnce().firstOrNull()?.uuid ?: SyncIds.mainChurchUuid
        val sundayTypeUuids = database.gatheringTypeDao().getAllOnce()
            .filter { it.deletedAt == null && it.isSundayService }
            .map { it.uuid }.toSet()
        val gatherings = database.gatheringDao().getAllOnce()
            .filter {
                it.deletedAt == null &&
                    it.locationUuid == loc &&
                    (gatheringUuid == null || it.uuid == gatheringUuid) &&
                    (!sundayOnly || gatheringUuid != null || it.typeUuid in sundayTypeUuids)
            }
            .associateBy { it.uuid }
        // 5.0 history-safe: past-period reports also receive removed (Trash)
        // members who have attendance history, so the marks they had while a
        // member stay in the totals; merged aliases are never counted twice.
        val presentUuids = if (includeRemoved) {
            database.attendanceDao().getActiveOnce()
                .filter { it.isPresent }
                .map { it.personUuid }
                .toSet()
        } else {
            emptySet()
        }
        val people = database.personDao().getAllOnce().filter { person ->
            person.mergedIntoUuid == null &&
                (includeGuests || !person.isGuest) &&
                (person.deletedAt == null || person.uuid in presentUuids)
        }
        // Only PRESENT marks count as attendance: absent rows are active but
        // never present, so every existing report keeps its old meaning.
        val legacy = database.attendanceDao().getActiveOnce()
            .filter { it.isPresent }
            .mapNotNull { record ->
                val gathering = gatherings[record.gatheringUuid] ?: return@mapNotNull null
                LegacyAttendance(
                    personUuid = record.personUuid,
                    dateEpochDay = gathering.dateEpochDay
                )
            }
        return people to legacy
    }

    private suspend fun sheetLegacyData(period: ExportPeriod): Pair<List<Person>, List<LegacyAttendance>> =
        legacyData(
            sundayOnly = true,
            gatheringUuid = period.gatheringUuid,
            includeGuests = true,
            // 5.0 history-safe: a past sheet keeps members who were later moved
            // to Trash when they still have attendance marks in the period, so
            // the printed sheet matches past attendance history.
            includeRemoved = true
        )

    suspend fun exportDocx(period: ExportPeriod): String {
        val current = settingsRepository.settings.first()
        val folderUri = current.folderUriString
            ?: throw BackupException("No export folder selected yet. Choose a folder in Settings.")
        val tree = FolderAccess.tree(context, folderUri)
            ?: throw BackupException("The selected folder is no longer available. Please choose it again in Settings.")

        val (people, legacyAttendance) = sheetLegacyData(period)
        val rows = AttendanceSheetBuilder.buildRows(people, legacyAttendance, period)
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
        val (people, legacyAttendance) = sheetLegacyData(period)
        return AttendanceSheetBuilder.buildRows(people, legacyAttendance, period)
    }

    /** DOCX bytes for a sheet written into the shareable cache folder (share sheet from preview). */
    suspend fun writeSheetTempFile(period: ExportPeriod): File {
        val (people, legacyAttendance) = sheetLegacyData(period)
        val rows = AttendanceSheetBuilder.buildRows(people, legacyAttendance, period)
        val pages = AttendanceSheetBuilder.chunkPages(rows)
        val templateBytes = context.assets.open("JILN_Attendance_Sheet.docx").use { it.readBytes() }
        val bytes = DocxWriter.write(templateBytes, period, pages)
        val dir = File(context.cacheDir, "shared_reports")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, period.fileName)
        file.writeBytes(bytes)
        return file
    }

    /** PDF bytes of the sheet pages (same drawing as the preview) for printing. */
    suspend fun sheetPdfBytes(period: ExportPeriod): ByteArray {
        val rows = buildSheetRows(period)
        return ph.jiln.attendance.export.SheetPdf.write(rows, period, loadLogoBitmap())
    }

    /** Authoritative location label from the DB (a rename shows up immediately). */
    private suspend fun resolveReportSpec(spec: ReportSpec): ReportSpec {
        seedDefaultsIfNeeded()
        val name = database.locationDao().getAllOnce().firstOrNull()?.name ?: "Location"
        // The weekly service day is a phone setting: every report resolves it
        // here so presets and older callers follow it too.
        val weeklyDay = settingsRepository.settings.first().weeklyServiceDay
        return spec.copy(locationLabel = name, weeklyServiceDay = weeklyDay)
    }

    suspend fun buildReport(spec: ReportSpec): ReportDocument {
        val resolvedSpec = resolveReportSpec(spec)
        val today = LocalDate.now()
        val document: ReportDocument = if (resolvedSpec.kind == ph.jiln.attendance.report.ReportKind.OVERALL) {
            seedDefaultsIfNeeded()
            ph.jiln.attendance.report.OverallReportBuilder.build(
                spec = resolvedSpec,
                people = database.personDao().getAllOnce(),
                gatherings = database.gatheringDao().getAllOnce(),
                locations = database.locationDao().getAllOnce(),
                types = database.gatheringTypeDao().getAllOnce(),
                attendance = database.attendanceDao().getAllOnce(),
                generatedAtMillis = System.currentTimeMillis(),
                includeRemoved = true
            )
        } else if (resolvedSpec.kind in ph.jiln.attendance.report.InsightReports.KINDS) {
            seedDefaultsIfNeeded()
            val gatherings = database.gatheringDao().getAllOnce()
            val attendance = database.attendanceDao().getAllOnce()
            val inputs = ph.jiln.attendance.report.InsightReportInputs(
                people = database.personDao().getAllOnce(),
                recorded = ph.jiln.attendance.data.MemberMetrics.recordedGatherings(gatherings, attendance),
                gatherings = gatherings.filter { it.deletedAt == null },
                types = database.gatheringTypeDao().getAllOnce(),
                tasks = database.followUpTaskDao().getAllOnce(),
                contacts = database.contactLogDao().getAllOnce(),
                qrTokens = database.personQrTokenDao().getAllOnce()
            )
            ph.jiln.attendance.report.InsightReports.build(
                spec = resolvedSpec,
                inputs = inputs,
                today = today,
                generatedAtMillis = System.currentTimeMillis()
            )
        } else {
            val (people, legacyAttendance) = legacyData(
                sundayOnly = true,
                includeGuests = true,
                includeRemoved = true
            )
            val built = ReportBuilder.build(
                spec = resolvedSpec,
                members = people,
                attendance = legacyAttendance,
                today = today,
                extras = reportExtras()
            )
            // 5.0 history-safe: say how many removed members are still counted.
            val removedKinds = setOf(
                ph.jiln.attendance.report.ReportKind.MONTHLY_SUMMARY,
                ph.jiln.attendance.report.ReportKind.SUNDAY_SERVICE,
                ph.jiln.attendance.report.ReportKind.TRENDS
            )
            val removedCount = if (resolvedSpec.kind in removedKinds) {
                people.count { it.deletedAt != null && !it.isGuest }
            } else 0
            if (removedCount > 0) {
                built.copy(
                    footnotes = built.footnotes + ReportBuilder.removedMembersNote(removedCount),
                    glossary = built.glossary + ph.jiln.attendance.report.GlossaryEntry(
                        "Removed members",
                        "Members deleted from the directory (moved to Trash) are kept in history: " +
                            "the times they were marked present before removal still count in totals, " +
                            "averages, unique people and rates for the period, as they did when they were members."
                    )
                )
            } else built
        }
        return if (resolvedSpec.audience == ph.jiln.attendance.report.ReportAudience.PUBLIC &&
            ph.jiln.attendance.report.PublicCopy.hidesDetails(resolvedSpec.kind)
        ) {
            ph.jiln.attendance.report.PublicCopy.redact(document)
        } else document
    }

    /**
     * The Insights / Pulse page numbers (5.1): deterministic, local and built
     * from the same people, gatherings and attendance as the reports.
     */
    suspend fun buildInsights(today: LocalDate = LocalDate.now()): Insights {
        val current = settingsRepository.settings.first()
        return InsightsEngine.build(
            today = today,
            people = database.personDao().getAllOnce(),
            gatherings = database.gatheringDao().getAllOnce(),
            attendance = database.attendanceDao().getAllOnce(),
            tasks = database.followUpTaskDao().getAllOnce(),
            contacts = database.contactLogDao().getAllOnce(),
            goals = current.goals,
            careSettings = CareSettings(absentThreshold = current.careAbsentThreshold),
            weeklyServiceDay = current.weeklyServiceDay
        )
    }

    /**
     * Attendance 2.0 extras for the classic reports: how many anonymous
     * walk-ins were counted at the door. Empty when no walk-ins exist, so old
     * reports do not change.
     */
    private suspend fun reportExtras(): ReportExtras {
        val gatherings = database.gatheringDao().getAllOnce().filter { it.deletedAt == null }
        val walkInsByDay = mutableMapOf<Long, Int>()
        for (g in gatherings) {
            if (g.walkInCount > 0) walkInsByDay[g.dateEpochDay] = (walkInsByDay[g.dateEpochDay] ?: 0) + g.walkInCount
        }
        return ReportExtras(
            walkInsByDay = walkInsByDay
        )
    }

    /** Event name list marked Member or Guest (PDF/CSV), including roles. */
    suspend fun buildEventList(gatheringUuid: String): ReportDocument {
        seedDefaultsIfNeeded()
        val gathering = database.gatheringDao().getByUuid(gatheringUuid)
            ?: throw BackupException("Gathering not found.")
        val location = database.locationDao().getByUuid(gathering.locationUuid)
        val type = database.gatheringTypeDao().getByUuid(gathering.typeUuid)
        // 5.0 history-safe: removed (Trash) members keep their place on the
        // list, marked Removed; merged aliases are never listed.
        val people = database.personDao().getAllOnce()
            .filter { it.mergedIntoUuid == null }
            .associateBy { it.uuid }
        // Only PRESENT marks are listed; absent rows are active but not attendees.
        val records = database.attendanceDao().getActiveOnce()
            .filter { it.isPresent && it.gatheringUuid == gatheringUuid }
            .mapNotNull { record -> people[record.personUuid]?.let { it to record } }
            .sortedWith(compareBy({ it.first.deletedAt != null }, { it.first.name.lowercase() }))
        val rows = records.mapIndexed { index, (person, _) ->
            listOf(
                (index + 1).toString(),
                person.name,
                if (person.isGuest) "Guest" else "Member",
                person.phone.ifBlank { "\u2014" },
                if (person.deletedAt != null) "Removed" else "Active"
            )
        }
        val removedListed = records.count { it.first.deletedAt != null }
        val membersCount = records.count { !it.first.isGuest }
        val guestsCount = records.count { it.first.isGuest }
        val date = DateUtils.fromEpochDay(gathering.dateEpochDay)
        return ReportDocument(
            kind = ph.jiln.attendance.report.ReportKind.OVERALL,
            title = "Attendance List — ${gathering.title}",
            subtitle = buildString {
                append(DateUtils.formatDisplay(date))
                append(" · ").append(location?.name ?: "Location")
                append(" · ").append(type?.name ?: "Gathering")
            },
            generatedAtMillis = System.currentTimeMillis(),
            sections = listOf(
                ph.jiln.attendance.report.KpiSection(
                    listOf(
                        ph.jiln.attendance.report.Kpi("Total listed", records.size.toString()),
                        ph.jiln.attendance.report.Kpi("Members", membersCount.toString()),
                        ph.jiln.attendance.report.Kpi("Guests", guestsCount.toString())
                    )
                ),
                if (rows.isEmpty()) {
                    ph.jiln.attendance.report.ParagraphSection("No one is listed for this gathering yet.")
                } else {
                    ph.jiln.attendance.report.TableSection(
                        title = "Name list",
                        headers = listOf("No.", "Name", "Member/Guest", "Cellphone", "Status"),
                        rows = rows,
                        columnWeights = listOf(0.5f, 2.2f, 1.1f, 1.2f, 0.9f),
                        aligns = listOf(
                            ph.jiln.attendance.report.CellAlign.CENTER,
                            ph.jiln.attendance.report.CellAlign.LEFT,
                            ph.jiln.attendance.report.CellAlign.CENTER,
                            ph.jiln.attendance.report.CellAlign.LEFT,
                            ph.jiln.attendance.report.CellAlign.CENTER
                        )
                    )
                }
            ),
            footnotes = listOf(
                "Guests are marked Guest and included on event lists.",
                if (removedListed > 0) "Includes $removedListed removed member${if (removedListed == 1) "" else "s"} (in the Trash), marked Removed." else "Removed members keep their place on the list, marked Removed."
            ),
            glossary = listOf(
                ph.jiln.attendance.report.GlossaryEntry("Members", "Non-guest people marked present for this gathering."),
                ph.jiln.attendance.report.GlossaryEntry("Guests", "Guest-status people marked present for this gathering."),
                ph.jiln.attendance.report.GlossaryEntry("Member/Guest", "Whether the person is a member or a guest in the app."),
                ph.jiln.attendance.report.GlossaryEntry("Status", "Removed means the member was deleted from the directory (moved to Trash) after attending; they stay on the list so the history is complete."),
                ph.jiln.attendance.report.GlossaryEntry("Total listed", "Everyone marked present for this gathering, including members since removed."),
                ph.jiln.attendance.report.GlossaryEntry("Cellphone", "The person's phone number on file; “—” means none recorded.")
            ),
            locationLabel = location?.name
        )
    }

    suspend fun exportEventList(gatheringUuid: String, format: ReportFormat): String {
        val current = settingsRepository.settings.first()
        val folderUri = current.folderUriString
            ?: throw BackupException("No export folder selected yet. Choose a folder in Settings.")
        val tree = FolderAccess.tree(context, folderUri)
            ?: throw BackupException("The selected folder is no longer available. Please choose it again in Settings.")
        val document = buildEventList(gatheringUuid)
        val bytes = when (format) {
            ReportFormat.PDF -> PdfWriter.write(document, loadLogoBitmap())
            ReportFormat.CSV -> ReportCsv.write(document)
            ReportFormat.XLSX -> ReportXlsx.write(document)
        }
        val gathering = database.gatheringDao().getByUuid(gatheringUuid)
        val safeTitle = (gathering?.title ?: "Event").trim().replace(Regex("[^A-Za-z0-9]+"), "_").trim('_')
        val locationName = gathering?.let { database.locationDao().getByUuid(it.locationUuid)?.name }
        val safeLocation = ReportLocationLabel.fileSafe(locationName ?: "Location")
        val date = gathering?.let { DateUtils.fromEpochDay(it.dateEpochDay) } ?: LocalDate.now()
        val fileName = "JILN_Event_${safeTitle}_${safeLocation}_${date}.${format.extension}"
        val exportsDir = FolderAccess.childDirectory(context, tree, BackupManager.EXPORTS_DIR)
        val uri = FolderAccess.createOrReplaceFile(context, exportsDir, format.mimeType, fileName)
        FolderAccess.writeBytes(context, uri, bytes)
        return fileName
    }

    // ---------- Report presets (Phase 6) ----------

    suspend fun listReportPresets(): List<ReportPreset> = database.reportPresetDao().getAllOnce()

    suspend fun saveReportPreset(
        name: String,
        state: ph.jiln.attendance.report.ReportSetupState,
        kind: ph.jiln.attendance.report.ReportKind = ph.jiln.attendance.report.ReportKind.OVERALL
    ): ReportPreset {
        val now = System.currentTimeMillis()
        val preset = ReportPreset(
            uuid = SyncIds.newPresetUuid(),
            name = name.trim().ifBlank { "Preset" },
            specJson = ReportPresetCodec.encode(state, kind),
            createdAt = now,
            updatedAt = now
        )
        database.reportPresetDao().upsert(preset)
        return preset
    }

    suspend fun deleteReportPreset(uuid: String) {
        database.reportPresetDao().deleteByUuid(uuid)
    }

    /** Renames a saved preset in place, keeping its filters. */
    suspend fun renameReportPreset(uuid: String, name: String): ReportPreset? {
        val existing = listReportPresets().firstOrNull { it.uuid == uuid } ?: return null
        val updated = existing.copy(name = name.trim().ifBlank { "Preset" }, updatedAt = System.currentTimeMillis())
        database.reportPresetDao().upsert(updated)
        return updated
    }

    /** Copies a saved preset under a new name ("Copy of ..."). */
    suspend fun duplicateReportPreset(uuid: String): ReportPreset? {
        val existing = listReportPresets().firstOrNull { it.uuid == uuid } ?: return null
        val now = System.currentTimeMillis()
        val copy = ReportPreset(
            uuid = SyncIds.newPresetUuid(),
            name = "Copy of ${existing.name}".take(60),
            specJson = existing.specJson,
            createdAt = now,
            updatedAt = now
        )
        database.reportPresetDao().upsert(copy)
        return copy
    }

    private fun loadLogoBitmap(): android.graphics.Bitmap? =
        runCatching {
            context.assets.open("logo_embedded.png").use { stream ->
                android.graphics.BitmapFactory.decodeStream(stream)
            }
        }.getOrNull()

    suspend fun reportBytes(spec: ReportSpec, format: ReportFormat): ByteArray {
        val document = buildReport(spec)
        return when (format) {
            ReportFormat.PDF -> PdfWriter.write(document, loadLogoBitmap())
            ReportFormat.CSV -> ReportCsv.write(document)
            ReportFormat.XLSX -> ReportXlsx.write(document)
        }
    }

    suspend fun exportReport(spec: ReportSpec, format: ReportFormat): String {
        val current = settingsRepository.settings.first()
        val folderUri = current.folderUriString
            ?: throw BackupException("No export folder selected yet. Choose a folder in Settings.")
        val tree = FolderAccess.tree(context, folderUri)
            ?: throw BackupException("The selected folder is no longer available. Please choose it again in Settings.")

        val resolvedSpec = resolveReportSpec(spec)
        val bytes = reportBytes(resolvedSpec, format)
        val exportsDir = FolderAccess.childDirectory(context, tree, BackupManager.EXPORTS_DIR)
        val fileName = resolvedSpec.fileName(format)
        val uri = FolderAccess.createOrReplaceFile(context, exportsDir, format.mimeType, fileName)
        FolderAccess.writeBytes(context, uri, bytes)
        return fileName
    }

    // ---------- Members CSV (5.0) ----------

    /**
     * Writes the member list (archived people included, merged ones left out)
     * as one CSV file in the export folder. With [includeRemoved] the people
     * in the Trash are written too, with the date they were removed. The same
     * file can be edited, extended or written by AI and imported back; rows
     * flagged Removed are skipped on import.
     */
    suspend fun exportMembersCsv(includeRemoved: Boolean = true): String {
        val current = settingsRepository.settings.first()
        val folderUri = current.folderUriString
            ?: throw BackupException("No export folder selected yet. Choose a folder in Settings.")
        val tree = FolderAccess.tree(context, folderUri)
            ?: throw BackupException("The selected folder is no longer available. Please choose it again in Settings.")
        val people = database.personDao().getAllOnce()
        val bytes = MemberCsv.export(people, includeRemoved = includeRemoved).toByteArray(Charsets.UTF_8)
        val exportsDir = FolderAccess.childDirectory(context, tree, BackupManager.EXPORTS_DIR)
        val fileName = MemberCsv.fileName()
        val uri = FolderAccess.createOrReplaceFile(context, exportsDir, MemberCsv.MIME, fileName)
        FolderAccess.writeBytes(context, uri, bytes)
        return fileName
    }

    /** Dry run for a Members CSV: preview rows, duplicates and new people before anything is saved. */
    suspend fun planMembersImport(csvText: String): MemberCsv.Plan {
        val existing = database.personDao().getActiveOnce()
        return MemberCsv.plan(csvText, existing)
    }

    /** Adds the reviewed new people; existing members are never touched. */
    suspend fun importMembers(people: List<Person>): Int {
        var saved = 0
        for (person in people) {
            addPerson(person.copy(uuid = ""))
            saved++
        }
        return saved
    }

    suspend fun writeReportTempFile(spec: ReportSpec, format: ReportFormat): File {
        val resolvedSpec = resolveReportSpec(spec)
        val bytes = reportBytes(resolvedSpec, format)
        val dir = File(context.cacheDir, "shared_reports")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, resolvedSpec.fileName(format))
        file.writeBytes(bytes)
        return file
    }

    // ---------- Report packets (5.1) ----------

    private suspend fun resolvePacketSpec(
        spec: ph.jiln.attendance.report.ReportPacketSpec
    ): ph.jiln.attendance.report.ReportPacketSpec {
        seedDefaultsIfNeeded()
        val weeklyDay = settingsRepository.settings.first().weeklyServiceDay
        return spec.copy(weeklyServiceDay = weeklyDay)
    }

    /**
     * Builds a packet's pages in memory without writing any PDF: the recipe's
     * reports (each through the same builders as a standalone report), their
     * page plan, the cover and the file name the export will use. The packet
     * preview draws these pages; Export PDF then writes them.
     */
    suspend fun buildPacketDraft(
        spec: ph.jiln.attendance.report.ReportPacketSpec
    ): ph.jiln.attendance.report.PacketDraft {
        val resolved = resolvePacketSpec(spec)
        val documents = ph.jiln.attendance.report.ReportPacketBuilder.specs(resolved).map { buildReport(it) }
        val logo = loadLogoBitmap()
        val plan = ph.jiln.attendance.report.ReportPacketBuilder.plan(
            recipeTitle = resolved.recipe.label,
            titles = documents.map { it.title },
            pageCounts = documents.map { ph.jiln.attendance.report.ReportPainter(it, logo).pageCount() }
        )
        val goals = if (resolved.includeGoalProgress) {
            runCatching { buildInsights(resolved.today).goals }.getOrDefault(emptyList())
        } else {
            emptyList()
        }
        val location = database.locationDao().getAllOnce().firstOrNull()?.name
        val cover = ph.jiln.attendance.report.PacketCover(
            title = resolved.recipe.label,
            subtitle = ph.jiln.attendance.report.ReportPacketBuilder.coverSubtitle(resolved, location),
            generatedAtMillis = System.currentTimeMillis(),
            preparedBy = resolved.preparedBy.trim(),
            notes = resolved.notes.trim(),
            goalLines = goals.map { goal ->
                ph.jiln.attendance.report.Kpi(
                    goal.label,
                    "${goal.current} / ${goal.target} (${goal.percentOfTarget}%)"
                )
            }
        )
        return ph.jiln.attendance.report.PacketDraft(
            spec = resolved,
            documents = documents,
            plan = plan,
            cover = cover,
            fileName = resolved.fileName(location)
        )
    }

    /**
     * Builds a packet in memory: the recipe's reports, their page plan, the
     * cover and the combined PDF bytes.
     */
    suspend fun buildPacket(
        spec: ph.jiln.attendance.report.ReportPacketSpec
    ): ph.jiln.attendance.report.PacketBuild =
        buildPacketDraft(spec).toBuild(loadLogoBitmap())

    /** Writes the packet PDF to Exports/Packets and returns its file name. */
    suspend fun exportPacket(spec: ph.jiln.attendance.report.ReportPacketSpec): String {
        val current = settingsRepository.settings.first()
        val folderUri = current.folderUriString
            ?: throw BackupException("No export folder selected yet. Choose a folder in Settings.")
        val tree = FolderAccess.tree(context, folderUri)
            ?: throw BackupException("The selected folder is no longer available. Please choose it again in Settings.")
        val draft = buildPacketDraft(spec)
        val built = draft.toBuild(loadLogoBitmap())
        val exportsDir = FolderAccess.childDirectory(context, tree, BackupManager.EXPORTS_DIR)
        val packetsDir = FolderAccess.childDirectory(context, exportsDir, BackupManager.PACKETS_DIR)
        val uri = FolderAccess.createOrReplaceFile(context, packetsDir, "application/pdf", draft.fileName)
        FolderAccess.writeBytes(context, uri, built.bytes)
        runCatching { settingsRepository.setPacketLastRecipe(draft.spec.recipe) }
        return draft.fileName
    }

    /** Temp copy of a packet PDF for the share sheet (cache only). */
    suspend fun writePacketTempFile(spec: ph.jiln.attendance.report.ReportPacketSpec): File {
        val draft = buildPacketDraft(spec)
        val dir = File(context.cacheDir, "shared_packets")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, draft.fileName)
        file.writeBytes(
            ph.jiln.attendance.report.ReportPacketWriter.write(
                draft.plan, draft.cover, draft.documents, loadLogoBitmap()
            )
        )
        return file
    }

    // ---------- Share cards (5.1) ----------

    private fun writeShareCardFile(content: ph.jiln.attendance.export.ShareCardContent, fileName: String): File {
        val png = ph.jiln.attendance.export.ShareCardRenderer.renderPng(content, loadLogoBitmap())
        val dir = File(context.cacheDir, "shared_cards")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, fileName)
        file.writeBytes(png)
        return file
    }

    /**
     * Aggregate Pulse card PNG (cache only, for the share sheet). Member names
     * appear only when the user turned the privacy switch on.
     */
    suspend fun writeInsightsShareCard(
        allowNames: Boolean = false,
        today: LocalDate = LocalDate.now()
    ): File {
        val insights = buildInsights(today)
        val people = database.personDao().getAllOnce().filter { it.deletedAt == null }
        val location = database.locationDao().getAllOnce().firstOrNull()?.name ?: "Location"
        val content = ph.jiln.attendance.export.ShareCardBuilder.forInsights(
            insights = insights,
            locationLabel = location,
            allowNames = allowNames,
            nameByUuid = people.associate { it.uuid to it.name },
            generatedAtMillis = System.currentTimeMillis()
        )
        return writeShareCardFile(content, "JILN_Pulse_Card_$today.png")
    }

    /** Pulse (5.1) CSV: aggregate numbers to the Exports subfolder of the chosen folder. */
    suspend fun exportInsightsCsv(today: LocalDate = LocalDate.now()): String {
        val current = settingsRepository.settings.first()
        val folderUri = current.folderUriString
            ?: throw BackupException("No export folder selected yet. Choose a folder in Settings.")
        val tree = FolderAccess.tree(context, folderUri)
            ?: throw BackupException("The selected folder is no longer available. Please choose it again in Settings.")
        val insights = buildInsights(today)
        val exportsDir = FolderAccess.childDirectory(context, tree, BackupManager.EXPORTS_DIR)
        val fileName = "JILN_Pulse_$today.csv"
        val uri = FolderAccess.createOrReplaceFile(context, exportsDir, "text/csv", fileName)
        FolderAccess.writeBytes(context, uri, InsightsEngine.csv(insights).toByteArray(Charsets.UTF_8))
        return fileName
    }

    // ---------- QR cards / stickers ----------

    suspend fun loadQrMembers(spec: QrExportSpec): List<Person> {
        awaitStartupNormalization()
        normalizeAllPeople()
        val people = database.personDao().getActiveOnce()
        return QrCardSelection.select(people, spec)
    }

    suspend fun loadQrCards(spec: QrExportSpec): List<Pair<Person, String>> {
        awaitStartupNormalization()
        normalizeAllPeople()
        val people = database.personDao().getActiveOnce()
        val tokens = database.personQrTokenDao().getActiveOnce()
        return QrCardSelection.selectWithTokens(people, tokens, spec)
    }

    suspend fun primaryTokenForPerson(personUuid: String): String? = primaryTokenFor(personUuid)

    private suspend fun primaryTokenFor(personUuid: String): String? =
        database.personQrTokenDao().getPrimaryForPerson(personUuid)?.token
            ?: database.personQrTokenDao().getActiveForPerson(personUuid).firstOrNull()?.token

    /** This phone's location name, printed above the member name on ID cards. */
    private suspend fun cardLocationName(): String {
        val all = database.locationDao().getAllOnce()
        return (all.firstOrNull { it.deletedAt == null } ?: all.firstOrNull())?.name ?: ""
    }

    suspend fun qrCardBytes(spec: QrExportSpec): ByteArray {
        // Same selection the preview uses: only active, unexpired, well-formed
        // tokens become cards, so the export and the scanner always agree.
        val cards = loadQrCards(spec)
        return QrCardPdfWriter.write(cards, spec.layout, loadLogoBitmap(), cardLocationName())
    }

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
        val cards = loadQrCards(spec)
        if (cards.isEmpty()) {
            throw BackupException("None of the selected members has a usable QR code. Regenerate the QR code in Member detail first.")
        }
        cards.forEachIndexed { index, (person, token) ->
            val bytes = QrCardImageWriter.writeCard(person, token, spec.layout, logo, cardLocationName())
            val fileName = QrCardImageFiles.imageName(index, person)
            val uri = FolderAccess.createOrReplaceFile(context, baseDir, "image/png", fileName)
            FolderAccess.writeBytes(context, uri, bytes)
        }
        return QrCardImageFiles.folderName(spec)
    }

    suspend fun writeQrCardsTempFile(spec: QrExportSpec): File {
        val bytes = qrCardBytes(spec)
        val dir = File(context.cacheDir, "shared_reports")
        if (!dir.exists()) dir.mkdirs()
        val file = File(dir, spec.fileName)
        file.writeBytes(bytes)
        return file
    }

    // ---------- Care Queue tasks & contact log (5.0, schema v6) ----------

    /**
     * Reconciles the durable follow-up tasks with the current attendance.
     *
     * - Creates the deterministic task for every care item that has none yet
     *   (idempotent: a second run writes nothing).
     * - Closes automatic tasks whose reason is gone (attended again, guest
     *   returned/promoted, birthday passed), recording how they closed.
     * - Carries over the Contacted / Snoozed choices made in the 5.0 preview
     *   builds, which kept them as plain id sets in settings.
     */
    suspend fun reconcileCareTasks(today: LocalDate = LocalDate.now()) {
        val device = deviceId()
        val people = database.personDao().getAllOnce()
        val gatherings = database.gatheringDao().getAllOnce()
        val attendance = database.attendanceDao().getAllOnce()
        val settings = settingsRepository.settings.first()
        val careSettings = CareSettings(absentThreshold = settings.careAbsentThreshold)
        val existing = database.followUpTaskDao().getAllOnce()
        val now = System.currentTimeMillis()
        val plan = CareTaskEngine.plan(
            today = today,
            people = people,
            gatherings = gatherings,
            attendance = attendance,
            settings = careSettings,
            existing = existing,
            now = now,
            deviceId = device
        )

        val personByUuid = people.associateBy { it.uuid }
        val items = CareRules.build(today, people, gatherings, attendance, careSettings)
        val itemIdByTask = items.associate { item ->
            val kind = CareTaskEngine.kindOf(item, personByUuid[item.personUuid])
            SyncIds.followUpTaskUuid(kind.name, item.personUuid, CareTaskEngine.anchorEpochDay(item, today)) to
                item.id
        }
        val legacyHandled = settings.careHandledIds
        val legacySnoozed = settings.careSnoozedIds
        var carried = false
        val creates = plan.create.map { task ->
            val itemId = itemIdByTask[task.uuid]
            when {
                itemId != null && itemId in legacyHandled -> {
                    carried = true
                    task.copy(status = FollowUpStatus.DONE.name, outcome = "Contacted")
                }
                itemId != null && itemId in legacySnoozed -> {
                    carried = true
                    task.copy(status = FollowUpStatus.SNOOZED.name)
                }
                else -> task
            }
        }
        if (creates.isEmpty() && plan.resolve.isEmpty()) return

        val toWrite = mutableListOf<FollowUpTask>()
        for (task in creates) {
            val (vv, _) = bumpedVector(task.versionMap)
            toWrite += task.copy(versionVector = vv)
        }
        for (task in plan.resolve) {
            val (vv, _) = bumpedVector(task.versionMap)
            toWrite += task.copy(versionVector = vv)
        }
        database.withTransaction { database.followUpTaskDao().insertAll(toWrite) }
        if (carried) {
            runCatching { settingsRepository.setCareHandledIds(emptySet()) }
            runCatching { settingsRepository.setCareSnoozedIds(emptySet()) }
        }
        dirty.set(true)
    }

    /** Moves a task to [status] (OPEN, SNOOZED or DONE). Closing records [outcome]. */
    suspend fun setCareTaskStatus(uuid: String, status: FollowUpStatus, outcome: String? = null) {
        val existing = database.followUpTaskDao().getByUuid(uuid) ?: return
        val device = deviceId()
        val now = System.currentTimeMillis()
        val (vv, _) = bumpedVector(existing.versionMap)
        val updated = existing.copy(
            status = status.name,
            outcome = if (status == FollowUpStatus.DONE) (outcome ?: existing.outcome ?: "Done") else null,
            updatedAt = now,
            updatedByDevice = device,
            versionVector = vv,
            deletedAt = null
        )
        database.followUpTaskDao().upsert(updated)
        dirty.set(true)
    }

    /** Adds a hand-made follow-up task (never auto-closed). */
    suspend fun addCustomCareTask(
        personUuid: String,
        note: String,
        dueEpochDay: Long? = null,
        assignedTo: String = ""
    ): FollowUpTask {
        val device = deviceId()
        val now = System.currentTimeMillis()
        val uuid = SyncIds.newTaskUuid()
        val task = FollowUpTask(
            uuid = uuid,
            personUuid = personUuid,
            kind = FollowUpKind.CUSTOM.name,
            status = FollowUpStatus.OPEN.name,
            dueEpochDay = dueEpochDay,
            assignedTo = assignedTo,
            note = note.trim(),
            auto = false,
            createdAt = now,
            updatedAt = now,
            updatedByDevice = device,
            versionVector = VersionVector.encode(mapOf(device to 1L))
        )
        database.followUpTaskDao().upsert(task)
        dirty.set(true)
        return task
    }

    /**
     * Records one contact with a person: stamps the log entry, and when
     * [taskUuid] is given and [closeTask] is true the task is marked Done with
     * [summary] as its outcome.
     */
    suspend fun logContact(
        personUuid: String,
        taskUuid: String? = null,
        method: ContactMethod = ContactMethod.OTHER,
        summary: String = "",
        nextStep: String = "",
        closeTask: Boolean = true,
        at: Long = System.currentTimeMillis()
    ): ContactLog {
        val device = deviceId()
        val log = ContactLog(
            uuid = SyncIds.newUuid(),
            personUuid = personUuid,
            taskUuid = taskUuid,
            at = at,
            method = method.name,
            summary = summary.trim(),
            nextStep = nextStep.trim(),
            createdAt = at,
            updatedAt = at,
            updatedByDevice = device,
            versionVector = VersionVector.encode(mapOf(device to 1L))
        )
        database.contactLogDao().upsert(log)
        if (taskUuid != null && closeTask) {
            setCareTaskStatus(taskUuid, FollowUpStatus.DONE, outcome = contactOutcome(method, summary))
        }
        dirty.set(true)
        return log
    }

    // ---------- 5.2 sample data (DEMO, removable in one tap) ----------

    /**
     * Adds the tagged sample members, a few past weekly services and their
     * attendance. Every sample record carries the DEMO marker so
     * [clearDemoData] removes it and never touches real records.
     */
    suspend fun seedDemoData(today: LocalDate = LocalDate.now()) {
        seedDefaultsIfNeeded()
        val location = database.locationDao().getAllOnce()
            .firstOrNull { it.deletedAt == null } ?: storeLocationName(DemoData.LOCATION_NAME)
        val locUuid = location.uuid
        val now = System.currentTimeMillis()
        val peopleNow = database.personDao().getActiveOnce()
        val membersNow = DemoData.MEMBERS
        // Older builds shipped shorter demo names ("Demo Member Â· Juan");
        // those rows are still DEMO, so replace them with the full records.
        val staleDemo = peopleNow.filter { DemoData.isDemoPerson(it) && membersNow.none { m -> m.name == it.name } }
        for (person in staleDemo) {
            deletePerson(person.uuid)
            removePersonForever(person.uuid)
        }
        val memberUuids = mutableListOf<String>()
        for (member in membersNow) {
            val joinedMillis = today.minusDays(member.joinedDaysAgo.toLong())
                .atStartOfDay(java.time.ZoneId.systemDefault()).toInstant().toEpochMilli()
            val existing = peopleNow.firstOrNull { DemoData.isDemoPerson(it) && it.name == member.name }
            if (existing != null) {
                // Earlier builds stamped every demo member as joined today;
                // give the existing row its realistic join date.
                if (existing.createdAt != joinedMillis) {
                    val device = deviceId()
                    val (vector, _) = bumpedVector(existing.versionMap)
                    database.personDao().update(
                        existing.copy(
                            createdAt = joinedMillis,
                            updatedAt = now,
                            updatedByDevice = device,
                            versionVector = vector
                        )
                    )
                }
                memberUuids += existing.uuid
                continue
            }
            val profile = Profile.fromCode(member.profileCode)
            val uuid = addPerson(
                Person(
                    uuid = SyncIds.newUuid(),
                    name = member.name,
                    phone = member.phone,
                    birthdateEpochDay = DemoData.birthdateEpochDay(member, today),
                    manualAge = member.age,
                    gender = member.gender.takeIf { it.isNotBlank() },
                    profile = profile.code,
                    status = if (profile.isGuest) PersonStatus.GUEST.name else PersonStatus.MEMBER.name,
                    homeLocationUuid = locUuid,
                    preferredName = member.nickname.takeIf { it.isNotBlank() },
                    notes = DemoData.NOTE_TAG + " " + member.note,
                    createdAt = joinedMillis,
                    updatedAt = now
                )
            )
            memberUuids += uuid
        }
        val serviceDay = settingsRepository.settings.first().weeklyServiceDay
        val dates = mutableListOf<LocalDate>()
        var cursor = today.minusDays(1)
        while (dates.size < DemoData.PAST_SERVICES) {
            if (cursor.dayOfWeek == serviceDay) dates += cursor
            cursor = cursor.minusDays(1)
        }
        val wantedDates = dates.map { it.toEpochDay() }.toSet()
        val existingDemo = database.gatheringDao().getAllOnce()
            .filter { it.deletedAt == null && DemoData.isDemoGathering(it) }
        val existingByDate = existingDemo.associateBy { it.dateEpochDay }
        // Demo services outside today's window (the weekly day changed, or the
        // demo was seeded on an older build) are removed so every demo row
        // belongs to the current three-month sample.
        for (gathering in existingDemo) {
            if (gathering.dateEpochDay !in wantedDates) deleteGathering(gathering.uuid)
        }
        dates.reversed().forEachIndexed { index, date ->
            val existing = existingByDate[date.toEpochDay()]
            val gatheringUuid = saveGathering(
                Gathering(
                    uuid = existing?.uuid ?: "",
                    typeUuid = SyncIds.sundayServiceTypeUuid,
                    locationUuid = locUuid,
                    dateEpochDay = date.toEpochDay(),
                    timeMinutes = DemoData.SERVICE_TIME_MINUTES,
                    walkInCount = DemoData.WALK_INS.getOrElse(index) { 0 },
                    title = DemoData.TITLE_PREFIX + DateUtils.weeklyServiceTitle(date),
                    notes = DemoData.NOTE_TAG,
                    createdAt = existing?.createdAt ?: now,
                    updatedAt = now
                )
            )
            seedDemoAttendance(gatheringUuid, index, memberUuids, membersNow)
        }
        settingsRepository.setDemoActive(true)
        markDirtyAndScheduleBackup()
    }

    /**
     * Brings the demo attendance of one service in line with [DemoData.MEMBERS]:
     * every demo member whose pattern includes [serviceIndex] is PRESENT, the
     * rest have no active row. Rows are written directly because past
     * attendance is locked by default and generated sample history must not
     * be blocked by that lock. Only demo people are touched.
     */
    private suspend fun seedDemoAttendance(
        gatheringUuid: String,
        serviceIndex: Int,
        memberUuids: List<String>,
        members: List<DemoMember>
    ) {
        val expected = members.indices
            .filter { serviceIndex in members[it].attended }
            .mapNotNull { memberUuids.getOrNull(it) }
            .toSet()
        val demoUuids = memberUuids.toSet()
        val activeRows = database.attendanceDao().getActiveForGathering(gatheringUuid)
            .filter { it.personUuid in demoUuids }
        val present = activeRows
            .filter { it.status == AttendanceStatus.PRESENT.name }
            .map { it.personUuid }
            .toSet()
        val now = System.currentTimeMillis()
        val device = deviceId()
        for (row in activeRows) {
            if (row.personUuid in expected) continue
            val (vector, _) = bumpedVector(row.versionMap)
            database.attendanceDao().upsert(
                row.copy(
                    updatedAt = now,
                    updatedByDevice = device,
                    versionVector = vector,
                    deletedAt = now
                )
            )
        }
        for (personUuid in expected) {
            if (personUuid in present) continue
            writeAttendanceStatus(personUuid, gatheringUuid, AttendanceStatus.PRESENT)
        }
    }
    /** Removes every DEMO record; real members and gatherings are untouched. */
    suspend fun clearDemoData() {
        val demoPeople = database.personDao().getActiveOnce().filter { DemoData.isDemoPerson(it) }
        for (person in demoPeople) {
            deletePerson(person.uuid)
            removePersonForever(person.uuid)
        }
        val demoGatherings = database.gatheringDao().getAllOnce()
            .filter { it.deletedAt == null && DemoData.isDemoGathering(it) }
        for (gathering in demoGatherings) deleteGathering(gathering.uuid)
        settingsRepository.setDemoActive(false)
        markDirtyAndScheduleBackup()
    }

    companion object {
        /** How a logged contact reads on a closed task. */
        fun contactOutcome(method: ContactMethod, summary: String): String {
            val verb = when (method) {
                ContactMethod.CALL -> "Called"
                ContactMethod.TEXT -> "Texted"
                ContactMethod.VISIT -> "Visited"
                ContactMethod.OTHER -> "Contacted"
            }
            val note = summary.trim()
            return if (note.isEmpty()) verb else "$verb — $note"
        }
    }
}

/** Legacy date-based attendance view fed to the existing builders in Phase 1. */
data class LegacyAttendance(
    val personUuid: String,
    val dateEpochDay: Long
) {
    val memberUuid: String get() = personUuid
}
