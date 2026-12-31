package ph.jiln.attendance.data

import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.RoomDatabase
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow

/** Profile categories printed in the PROFILE section of the attendance sheet. */
enum class Profile(
    val code: String,
    val title: String,
    val description: String,
    val ageHint: String
) {
    M("M", "Adult Men", "Adult men, 36 years old and above", "36+ yrs"),
    W("W", "Adult Women", "Adult women, 36 years old and above", "36+ yrs"),
    YA("YA", "Young Adult", "Young adult, men and women 23–35 years old", "23–35 yrs"),
    KKB("KKB", "Young People", "Young people, 13–22 years old", "13–22 yrs"),
    KIDS("KIDS", "Children", "Children, 3–12 years old", "3–12 yrs"),
    FT("FT", "First Timer", "First-time attendee", "First visit"),
    VISIT("VISIT", "Visitor", "Visiting guest", "Guest");

    /** Optional checks: FT/VISIT ride beside a main (age-band) profile, never replace it. */
    val isGuest: Boolean get() = this == FT || this == VISIT

    /** Main profiles are the age bands; they can never be the optional check. */
    val isAgeBand: Boolean get() = !isGuest

    companion object {
        fun fromCode(code: String): Profile = entries.firstOrNull { it.code == code } ?: FT

        /** Main profiles shown in the primary chooser (M, W, YA, KKB, KIDS). */
        val mainProfiles: List<Profile> get() = entries.filter { it.isAgeBand }

        /** Optional profiles shown in the optional picker (FT, VISIT). */
        val optionalProfiles: List<Profile> get() = entries.filter { it.isGuest }
    }
}

enum class Gender(val label: String) {
    MALE("Male"),
    FEMALE("Female")
}

/** MEMBER/GUEST person status; independent of FT/VISIT profile checks. */
enum class PersonStatus {
    MEMBER,
    GUEST;

    companion object {
        fun fromName(name: String?): PersonStatus =
            entries.firstOrNull { it.name.equals(name?.trim(), ignoreCase = true) } ?: MEMBER
    }
}

enum class AttendanceRole {
    ATTENDEE;

    companion object {
        /** Older backups may say SERVING; every mark now counts as present. */
        fun fromName(name: String?): AttendanceRole = ATTENDEE
    }
}

/**
 * Attendance 2.0 (schema v4): PRESENT counts as attended; EXCUSED means the
 * member told us in advance they could not come, so the Sunday is neither
 * attended nor a miss. Unknown values decode as PRESENT (old rows and old
 * backups stay exactly as they were).
 */
enum class AttendanceStatus(val label: String) {
    PRESENT("Present"),
    EXCUSED("Excused");

    companion object {
        fun fromName(name: String?): AttendanceStatus =
            entries.firstOrNull { it.name.equals(name?.trim(), ignoreCase = true) } ?: PRESENT
    }
}

/** How an attendance mark was made. Recorded for history and reports only. */
enum class AttendanceMethod(val label: String) {
    MANUAL("Manual"),
    QR("QR scan"),
    BULK("Mark all"),
    IMPORT("Import"),
    KIOSK("Kiosk");

    companion object {
        fun fromName(name: String?): AttendanceMethod =
            entries.firstOrNull { it.name.equals(name?.trim(), ignoreCase = true) } ?: MANUAL
    }
}

// ---------------------------------------------------------------------------
// v3 schema. Scoped to the first Sunday service at Main Church for Phase 1;
// locations/types/roles are seeded or defaulted so later phases can use them.
// ---------------------------------------------------------------------------

@Entity(
    tableName = "locations",
    indices = [Index(value = ["name"])]
)
data class Location(
    @PrimaryKey val uuid: String,
    val name: String,
    val isMainChurch: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val updatedByDevice: String = LEGACY_DEVICE_ID,
    val versionVector: String = "",
    val deletedAt: Long? = null
) {
    val versionMap: Map<String, Long> get() = VersionVector.decode(versionVector)
    val isDeleted: Boolean get() = deletedAt != null

    companion object {
        fun mainChurch(now: Long = System.currentTimeMillis()): Location = Location(
            uuid = SyncIds.mainChurchUuid,
            name = "Main Church",
            isMainChurch = true,
            sortOrder = 0,
            createdAt = now,
            updatedAt = now,
            updatedByDevice = LEGACY_DEVICE_ID,
            versionVector = VersionVector.encode(mapOf(LEGACY_DEVICE_ID to 1L))
        )
    }
}

@Entity(
    tableName = "gathering_types",
    indices = [Index(value = ["name"])]
)
data class GatheringType(
    @PrimaryKey val uuid: String,
    val name: String,
    val isSundayService: Boolean = false,
    val sortOrder: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val updatedByDevice: String = LEGACY_DEVICE_ID,
    val versionVector: String = "",
    val deletedAt: Long? = null
) {
    val versionMap: Map<String, Long> get() = VersionVector.decode(versionVector)
    val isDeleted: Boolean get() = deletedAt != null

    companion object {
        fun defaults(now: Long = System.currentTimeMillis()): List<GatheringType> = listOf(
            GatheringType(
                uuid = SyncIds.sundayServiceTypeUuid, name = "Sunday Service",
                isSundayService = true, sortOrder = 0, createdAt = now, updatedAt = now,
                versionVector = VersionVector.encode(mapOf(LEGACY_DEVICE_ID to 1L))
            ),
            GatheringType(
                uuid = SyncIds.prayerMeetingTypeUuid, name = "Prayer Meeting",
                sortOrder = 1, createdAt = now, updatedAt = now,
                versionVector = VersionVector.encode(mapOf(LEGACY_DEVICE_ID to 1L))
            ),
            GatheringType(
                uuid = SyncIds.tithersNightTypeUuid, name = "Tithers Night",
                sortOrder = 2, createdAt = now, updatedAt = now,
                versionVector = VersionVector.encode(mapOf(LEGACY_DEVICE_ID to 1L))
            ),
            GatheringType(
                uuid = SyncIds.anniversaryTypeUuid, name = "Anniversary",
                sortOrder = 3, createdAt = now, updatedAt = now,
                versionVector = VersionVector.encode(mapOf(LEGACY_DEVICE_ID to 1L))
            ),
            GatheringType(
                uuid = SyncIds.christmasPartyTypeUuid, name = "Christmas Party",
                sortOrder = 4, createdAt = now, updatedAt = now,
                versionVector = VersionVector.encode(mapOf(LEGACY_DEVICE_ID to 1L))
            ),
            GatheringType(
                uuid = SyncIds.otherTypeUuid, name = "Other",
                sortOrder = 5, createdAt = now, updatedAt = now,
                versionVector = VersionVector.encode(mapOf(LEGACY_DEVICE_ID to 1L))
            )
        )
    }
}

@Entity(
    tableName = "people",
    indices = [
        Index(value = ["name"]),
        Index(value = ["homeLocationUuid"]),
        Index(value = ["status"])
    ]
)
data class Person(
    @PrimaryKey val uuid: String,
    val name: String,
    val phone: String = "",
    val birthdateEpochDay: Long? = null,
    val manualAge: Int? = null,
    val gender: String? = null,
    val profile: String = Profile.FT.code,
    val secondaryProfile: String? = null,
    val status: String = PersonStatus.MEMBER.name,
    val homeLocationUuid: String? = null,
    val notes: String = "",
    val isArchived: Boolean = false,
    val archivedAt: Long? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val updatedByDevice: String = LEGACY_DEVICE_ID,
    val versionVector: String = "",
    val deletedAt: Long? = null,
    val mergedIntoUuid: String? = null,
    /** Optional preferred name / nickname (schema v7). */
    val preferredName: String? = null
) {
    val statusEnum: PersonStatus get() = PersonStatus.fromName(status)
    val isGuest: Boolean get() = statusEnum == PersonStatus.GUEST
    val isDeleted: Boolean get() = deletedAt != null
    val versionMap: Map<String, Long> get() = VersionVector.decode(versionVector)
    val profileEnum: Profile get() = Profile.fromCode(profile)

    val secondaryProfileEnum: Profile?
        get() {
            val code = secondaryProfile?.trim()?.uppercase() ?: return null
            val parsed = Profile.entries.firstOrNull { it.code == code } ?: return null
            return if (parsed.isGuest && parsed != profileEnum) parsed else null
        }

    val allProfileEnums: List<Profile>
        get() = listOfNotNull(profileEnum, secondaryProfileEnum)

    fun hasProfile(profile: Profile): Boolean =
        profileEnum == profile || secondaryProfileEnum == profile

    val profileDisplayCode: String
        get() = allProfileEnums.joinToString(" + ") { it.code }

    val genderEnum: Gender? get() = gender?.let { runCatching { Gender.valueOf(it) }.getOrNull() }
}

@Entity(
    tableName = "person_qr_tokens",
    foreignKeys = [
        ForeignKey(
            entity = Person::class,
            parentColumns = ["uuid"],
            childColumns = ["personUuid"],
            onDelete = ForeignKey.NO_ACTION
        )
    ],
    indices = [Index(value = ["personUuid"])]
)
data class PersonQrToken(
    @PrimaryKey val token: String,
    val personUuid: String,
    val isPrimary: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val updatedByDevice: String = LEGACY_DEVICE_ID,
    val versionVector: String = "",
    val deletedAt: Long? = null,
    /** Epoch millis after which the card stops working; null = never expires. */
    val expiresAt: Long? = null,
    /** Optional label such as "ID card", "Sticker" or "Temporary pass". */
    val purpose: String? = null
) {
    val versionMap: Map<String, Long> get() = VersionVector.decode(versionVector)
    val isDeleted: Boolean get() = deletedAt != null
}

/**
 * Phase 1 always uses the canonical first-Sunday-service UUID for the
 * Main Church on a date. Later phases may add non-Sunday/extra gatherings.
 */
@Entity(
    tableName = "gatherings",
    foreignKeys = [
        ForeignKey(
            entity = GatheringType::class,
            parentColumns = ["uuid"],
            childColumns = ["typeUuid"],
            onDelete = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = Location::class,
            parentColumns = ["uuid"],
            childColumns = ["locationUuid"],
            onDelete = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(value = ["locationUuid", "dateEpochDay"]),
        Index(value = ["dateEpochDay"]),
        Index(value = ["typeUuid"])
    ]
)
data class Gathering(
    @PrimaryKey val uuid: String,
    val typeUuid: String,
    val locationUuid: String,
    val dateEpochDay: Long,
    val timeMinutes: Int? = null,
    val title: String,
    val notes: String = "",
    /** Anonymous visitors and children counted at the door without a person record. */
    val walkInCount: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val updatedByDevice: String = LEGACY_DEVICE_ID,
    val versionVector: String = "",
    val deletedAt: Long? = null
) {
    val versionMap: Map<String, Long> get() = VersionVector.decode(versionVector)
    val isDeleted: Boolean get() = deletedAt != null

    companion object {
        fun mainSundayService(dateEpochDay: Long, now: Long = System.currentTimeMillis()): Gathering {
            val loc = SyncIds.mainChurchUuid
            val type = SyncIds.sundayServiceTypeUuid
            return Gathering(
                uuid = SyncIds.sundayGatheringUuid(loc, dateEpochDay),
                typeUuid = type,
                locationUuid = loc,
                dateEpochDay = dateEpochDay,
                timeMinutes = null,
                title = "Sunday Service",
                createdAt = now,
                updatedAt = now,
                updatedByDevice = LEGACY_DEVICE_ID,
                versionVector = VersionVector.encode(mapOf(LEGACY_DEVICE_ID to 1L))
            )
        }
    }
}

@Entity(
    tableName = "attendance",
    foreignKeys = [
        ForeignKey(
            entity = Person::class,
            parentColumns = ["uuid"],
            childColumns = ["personUuid"],
            onDelete = ForeignKey.NO_ACTION
        ),
        ForeignKey(
            entity = Gathering::class,
            parentColumns = ["uuid"],
            childColumns = ["gatheringUuid"],
            onDelete = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(value = ["personUuid", "gatheringUuid"], unique = true),
        Index(value = ["gatheringUuid", "deletedAt"]),
        Index(value = ["personUuid"])
    ]
)
data class AttendanceRecord(
    @PrimaryKey val uuid: String,
    val personUuid: String,
    val gatheringUuid: String,
    val role: String = AttendanceRole.ATTENDEE.name,
    val status: String = AttendanceStatus.PRESENT.name,
    /** When the person checked in at the door or was marked; null on old rows. */
    val checkedInAt: Long? = null,
    val method: String = AttendanceMethod.MANUAL.name,
    val note: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val updatedByDevice: String = LEGACY_DEVICE_ID,
    val versionVector: String = "",
    val deletedAt: Long? = null
) {
    val roleEnum: AttendanceRole get() = AttendanceRole.fromName(role)
    val statusEnum: AttendanceStatus get() = AttendanceStatus.fromName(status)
    val methodEnum: AttendanceMethod get() = AttendanceMethod.fromName(method)
    val isDeleted: Boolean get() = deletedAt != null
    /** Active and counted as attended. */
    val isPresent: Boolean get() = deletedAt == null && statusEnum == AttendanceStatus.PRESENT
    /** Active and excused: neither present nor absent. */
    val isExcused: Boolean get() = deletedAt == null && statusEnum == AttendanceStatus.EXCUSED
    val versionMap: Map<String, Long> get() = VersionVector.decode(versionVector)
}

/**
 * One follow-up task in the Care Queue (schema v6). Tasks created by the care
 * rules have a deterministic UUID ([SyncIds.followUpTaskUuid]); custom ones
 * get a random UUID. [outcome] records how a task was closed.
 */
@Entity(
    tableName = "follow_up_tasks",
    foreignKeys = [
        ForeignKey(
            entity = Person::class,
            parentColumns = ["uuid"],
            childColumns = ["personUuid"],
            onDelete = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(value = ["personUuid"]),
        Index(value = ["status"]),
        Index(value = ["dueEpochDay"])
    ]
)
data class FollowUpTask(
    @PrimaryKey val uuid: String,
    val personUuid: String,
    val kind: String = FollowUpKind.CUSTOM.name,
    val status: String = FollowUpStatus.OPEN.name,
    val dueEpochDay: Long? = null,
    val assignedTo: String = "",
    val note: String = "",
    /** How the task was closed, e.g. "Attended again — closed automatically". */
    val outcome: String? = null,
    /** True when the care rules created it; custom tasks are never auto-closed. */
    val auto: Boolean = true,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val updatedByDevice: String = LEGACY_DEVICE_ID,
    val versionVector: String = "",
    val deletedAt: Long? = null
) {
    val kindEnum: FollowUpKind get() = FollowUpKind.fromName(kind)
    val statusEnum: FollowUpStatus get() = FollowUpStatus.fromName(status)
    val isDeleted: Boolean get() = deletedAt != null
    val versionMap: Map<String, Long> get() = VersionVector.decode(versionVector)
}

/** One contact attempt with a person, optionally tied to a follow-up task. */
@Entity(
    tableName = "contact_logs",
    foreignKeys = [
        ForeignKey(
            entity = Person::class,
            parentColumns = ["uuid"],
            childColumns = ["personUuid"],
            onDelete = ForeignKey.NO_ACTION
        )
    ],
    indices = [
        Index(value = ["personUuid"]),
        Index(value = ["taskUuid"])
    ]
)
data class ContactLog(
    @PrimaryKey val uuid: String,
    val personUuid: String,
    val taskUuid: String? = null,
    val at: Long = System.currentTimeMillis(),
    val method: String = ContactMethod.OTHER.name,
    val summary: String = "",
    val nextStep: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val updatedByDevice: String = LEGACY_DEVICE_ID,
    val versionVector: String = "",
    val deletedAt: Long? = null
) {
    val methodEnum: ContactMethod get() = ContactMethod.fromName(method)
    val isDeleted: Boolean get() = deletedAt != null
    val versionMap: Map<String, Long> get() = VersionVector.decode(versionVector)
}

@Entity(tableName = "report_presets")
data class ReportPreset(
    @PrimaryKey val uuid: String,
    val name: String,
    val specJson: String,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

// ---------------------------------------------------------------------------
// DAOs
// ---------------------------------------------------------------------------

@Dao
interface LocationDao {
    @Query("SELECT * FROM locations ORDER BY sortOrder ASC, LOWER(name) ASC")
    fun observeAll(): Flow<List<Location>>

    @Query("SELECT * FROM locations ORDER BY sortOrder ASC, LOWER(name) ASC")
    suspend fun getAllOnce(): List<Location>

    @Query("SELECT * FROM locations WHERE uuid = :uuid")
    suspend fun getByUuid(uuid: String): Location?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(location: Location)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(locations: List<Location>)

    @Query("DELETE FROM locations")
    suspend fun deleteAll()
}

@Dao
interface GatheringTypeDao {
    @Query("SELECT * FROM gathering_types ORDER BY sortOrder ASC, LOWER(name) ASC")
    fun observeAll(): Flow<List<GatheringType>>

    @Query("SELECT * FROM gathering_types ORDER BY sortOrder ASC, LOWER(name) ASC")
    suspend fun getAllOnce(): List<GatheringType>

    @Query("SELECT * FROM gathering_types WHERE uuid = :uuid")
    suspend fun getByUuid(uuid: String): GatheringType?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(type: GatheringType)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(types: List<GatheringType>)

    @Query("DELETE FROM gathering_types")
    suspend fun deleteAll()
}

@Dao
interface PersonDao {
    @Query("SELECT * FROM people WHERE deletedAt IS NULL ORDER BY LOWER(name) ASC")
    fun observeActive(): Flow<List<Person>>

    @Query("SELECT * FROM people WHERE deletedAt IS NULL ORDER BY LOWER(name) ASC")
    suspend fun getActiveOnce(): List<Person>

    @Query("SELECT * FROM people ORDER BY LOWER(name) ASC")
    suspend fun getAllOnce(): List<Person>

    @Query("SELECT * FROM people WHERE deletedAt IS NOT NULL ORDER BY deletedAt DESC")
    fun observeTrashed(): Flow<List<Person>>

    @Query("SELECT * FROM people WHERE uuid = :uuid")
    fun observeByUuid(uuid: String): Flow<Person?>

    @Query("SELECT * FROM people WHERE uuid = :uuid")
    suspend fun getByUuid(uuid: String): Person?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(person: Person)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(people: List<Person>)

    @Update
    suspend fun update(person: Person)

    @Query(
        "UPDATE people SET isArchived = :archived, archivedAt = :archivedAt, " +
            "updatedAt = :updatedAt, updatedByDevice = :updatedByDevice, " +
            "versionVector = :versionVector WHERE uuid = :uuid"
    )
    suspend fun setArchived(
        uuid: String,
        archived: Boolean,
        archivedAt: Long?,
        updatedAt: Long,
        updatedByDevice: String,
        versionVector: String
    )

    @Query("DELETE FROM people")
    suspend fun deleteAll()

    @Query("DELETE FROM people WHERE uuid = :uuid")
    suspend fun deleteByUuid(uuid: String)

    @Query(
        "SELECT * FROM people WHERE deletedAt IS NULL AND LOWER(TRIM(name)) = LOWER(TRIM(:name)) AND uuid != :excludeUuid LIMIT 1"
    )
    suspend fun findDuplicate(name: String, excludeUuid: String): Person?

    @Query("SELECT * FROM people WHERE mergedIntoUuid IS NOT NULL")
    suspend fun getMergedAliases(): List<Person>
}

@Dao
interface PersonQrTokenDao {
    @Query("SELECT * FROM person_qr_tokens WHERE deletedAt IS NULL")
    suspend fun getActiveOnce(): List<PersonQrToken>

    @Query("SELECT * FROM person_qr_tokens ORDER BY token ASC")
    suspend fun getAllOnce(): List<PersonQrToken>

    @Query("SELECT * FROM person_qr_tokens WHERE token = :token AND deletedAt IS NULL LIMIT 1")
    suspend fun findActiveByToken(token: String): PersonQrToken?

    @Query("SELECT * FROM person_qr_tokens WHERE token = :token LIMIT 1")
    suspend fun getByToken(token: String): PersonQrToken?

    @Query("SELECT * FROM person_qr_tokens WHERE personUuid = :personUuid AND deletedAt IS NULL ORDER BY isPrimary DESC")
    suspend fun getActiveForPerson(personUuid: String): List<PersonQrToken>

    @Query("SELECT * FROM person_qr_tokens WHERE personUuid = :personUuid AND isPrimary = 1 AND deletedAt IS NULL LIMIT 1")
    suspend fun getPrimaryForPerson(personUuid: String): PersonQrToken?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(token: PersonQrToken)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tokens: List<PersonQrToken>)

    @Query("DELETE FROM person_qr_tokens")
    suspend fun deleteAll()

    @Query("DELETE FROM person_qr_tokens WHERE personUuid = :personUuid")
    suspend fun deleteForPerson(personUuid: String)
}

@Dao
interface GatheringDao {
    @Query("SELECT * FROM gatherings ORDER BY dateEpochDay ASC, timeMinutes ASC")
    fun observeAll(): Flow<List<Gathering>>

    @Query("SELECT * FROM gatherings ORDER BY dateEpochDay ASC, timeMinutes ASC")
    suspend fun getAllOnce(): List<Gathering>

    @Query("SELECT * FROM gatherings WHERE uuid = :uuid")
    suspend fun getByUuid(uuid: String): Gathering?

    @Query("SELECT * FROM gatherings WHERE uuid = :uuid")
    fun observeByUuid(uuid: String): Flow<Gathering?>

    @Query("SELECT * FROM gatherings WHERE locationUuid = :locationUuid AND dateEpochDay = :dateEpochDay AND deletedAt IS NULL")
    suspend fun getActiveForLocationDate(locationUuid: String, dateEpochDay: Long): List<Gathering>

    @Query("SELECT * FROM gatherings WHERE dateEpochDay = :dateEpochDay AND deletedAt IS NULL")
    suspend fun getActiveForDate(dateEpochDay: Long): List<Gathering>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(gathering: Gathering)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(gatherings: List<Gathering>)

    @Update
    suspend fun update(gathering: Gathering)

    @Query("DELETE FROM gatherings")
    suspend fun deleteAll()
}

@Dao
interface AttendanceDao {
    @Query("SELECT * FROM attendance WHERE deletedAt IS NULL ORDER BY gatheringUuid ASC")
    fun observeActive(): Flow<List<AttendanceRecord>>

    @Query("SELECT * FROM attendance WHERE deletedAt IS NULL ORDER BY gatheringUuid ASC")
    suspend fun getActiveOnce(): List<AttendanceRecord>

    @Query("SELECT * FROM attendance ORDER BY gatheringUuid ASC")
    suspend fun getAllOnce(): List<AttendanceRecord>

    @Query("SELECT * FROM attendance WHERE gatheringUuid = :gatheringUuid AND deletedAt IS NULL")
    suspend fun getActiveForGathering(gatheringUuid: String): List<AttendanceRecord>

    @Query("SELECT * FROM attendance WHERE personUuid = :personUuid AND gatheringUuid = :gatheringUuid LIMIT 1")
    suspend fun getByPersonAndGathering(personUuid: String, gatheringUuid: String): AttendanceRecord?

    @Query("SELECT * FROM attendance WHERE personUuid = :personUuid AND deletedAt IS NULL")
    suspend fun getActiveForPerson(personUuid: String): List<AttendanceRecord>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(record: AttendanceRecord): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(record: AttendanceRecord)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(records: List<AttendanceRecord>)

    @Update
    suspend fun update(record: AttendanceRecord)

    @Query("DELETE FROM attendance")
    suspend fun deleteAll()

    @Query("DELETE FROM attendance WHERE uuid = :uuid")
    suspend fun deleteByUuid(uuid: String)

    @Query("DELETE FROM attendance WHERE personUuid = :personUuid")
    suspend fun deleteForPerson(personUuid: String)
}

@Dao
interface ReportPresetDao {
    @Query("SELECT * FROM report_presets ORDER BY LOWER(name) ASC")
    fun observeAll(): Flow<List<ReportPreset>>

    @Query("SELECT * FROM report_presets ORDER BY LOWER(name) ASC")
    suspend fun getAllOnce(): List<ReportPreset>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(preset: ReportPreset)

    @Query("DELETE FROM report_presets WHERE uuid = :uuid")
    suspend fun deleteByUuid(uuid: String)

    @Query("DELETE FROM report_presets")
    suspend fun deleteAll()
}

@Dao
interface FollowUpTaskDao {
    @Query("SELECT * FROM follow_up_tasks ORDER BY createdAt ASC")
    fun observeAll(): Flow<List<FollowUpTask>>

    @Query("SELECT * FROM follow_up_tasks ORDER BY createdAt ASC")
    suspend fun getAllOnce(): List<FollowUpTask>

    @Query("SELECT * FROM follow_up_tasks WHERE uuid = :uuid")
    suspend fun getByUuid(uuid: String): FollowUpTask?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(task: FollowUpTask)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(tasks: List<FollowUpTask>)

    @Query("DELETE FROM follow_up_tasks")
    suspend fun deleteAll()

    @Query("DELETE FROM follow_up_tasks WHERE personUuid = :personUuid")
    suspend fun deleteForPerson(personUuid: String)
}

@Dao
interface ContactLogDao {
    @Query("SELECT * FROM contact_logs ORDER BY at DESC")
    fun observeAll(): Flow<List<ContactLog>>

    @Query("SELECT * FROM contact_logs ORDER BY at DESC")
    suspend fun getAllOnce(): List<ContactLog>

    @Query("SELECT * FROM contact_logs WHERE personUuid = :personUuid ORDER BY at DESC")
    suspend fun getForPerson(personUuid: String): List<ContactLog>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(log: ContactLog)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(logs: List<ContactLog>)

    @Query("DELETE FROM contact_logs")
    suspend fun deleteAll()

    @Query("DELETE FROM contact_logs WHERE personUuid = :personUuid")
    suspend fun deleteForPerson(personUuid: String)
}

@Database(
    entities = [
        Location::class,
        GatheringType::class,
        Person::class,
        PersonQrToken::class,
        Gathering::class,
        AttendanceRecord::class,
        ReportPreset::class,
        FollowUpTask::class,
        ContactLog::class
    ],
    version = 7,
    exportSchema = true
)
abstract class JilnDatabase : RoomDatabase() {
    abstract fun locationDao(): LocationDao
    abstract fun gatheringTypeDao(): GatheringTypeDao
    abstract fun personDao(): PersonDao
    abstract fun personQrTokenDao(): PersonQrTokenDao
    abstract fun gatheringDao(): GatheringDao
    abstract fun attendanceDao(): AttendanceDao
    abstract fun reportPresetDao(): ReportPresetDao
    abstract fun followUpTaskDao(): FollowUpTaskDao
    abstract fun contactLogDao(): ContactLogDao

    companion object {
        /**
         * v1 → v2: adds the optional secondary profile check and the random
         * QR token. Both columns start NULL (SQLite allows many NULLs in the
         * unique index); startup normalization assigns tokens and derives
         * birthdate-based profiles right after migration, before any backup.
         */
        val MIGRATION_1_2: Migration = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE members ADD COLUMN secondaryProfile TEXT")
                db.execSQL("ALTER TABLE members ADD COLUMN qrToken TEXT")
                db.execSQL(
                    "CREATE UNIQUE INDEX IF NOT EXISTS index_members_qrToken " +
                        "ON members (qrToken)"
                )
            }
        }

        /**
         * v2 → v3 (Phase 1 foundation). Copies every existing member,
         * QR token and Sunday attendance mark into the new schema:
         * Main Church location, Sunday Service type, one canonical Sunday
         * gathering per old attendance date. Existing QR token strings are
         * preserved exactly so printed cards keep working. The old database
         * file must already have been copied by [DbSafetyCopier] before
         * Room opens; this migration itself never runs without that copy.
         */
        val MIGRATION_2_3: Migration = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                val now = System.currentTimeMillis()
                createV3Tables(db)
                seedDefaults(db, now)
                migrateMembersAndTokens(db, now)
                migrateAttendance(db, now)
                db.execSQL("DROP TABLE IF EXISTS members")
            }
        }

        /**
         * v3 → v4 (Attendance 2.0). Every new column is optional or has a
         * default that reproduces the old behaviour: existing rows become
         * manual PRESENT marks and gatherings have zero walk-ins, so old
         * backups and reports read exactly as before.
         */
        val MIGRATION_3_4: Migration = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `attendance` ADD COLUMN `status` TEXT NOT NULL DEFAULT 'PRESENT'")
                db.execSQL("ALTER TABLE `attendance` ADD COLUMN `checkedInAt` INTEGER")
                db.execSQL("ALTER TABLE `attendance` ADD COLUMN `method` TEXT NOT NULL DEFAULT 'MANUAL'")
                db.execSQL("ALTER TABLE `attendance` ADD COLUMN `note` TEXT")
                db.execSQL("ALTER TABLE `gatherings` ADD COLUMN `walkInCount` INTEGER NOT NULL DEFAULT 0")
            }
        }

        /**
         * v4 -> v5 (Scanner 2.0). Cards gain an optional expiry time and
         * purpose label. Both start NULL: every card printed before 5.0 keeps
         * working exactly as it did.
         */
        val MIGRATION_4_5: Migration = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `person_qr_tokens` ADD COLUMN `expiresAt` INTEGER")
                db.execSQL("ALTER TABLE `person_qr_tokens` ADD COLUMN `purpose` TEXT")
            }
        }

        /**
         * v5 -> v6 (Care tables). Adds the durable follow-up tasks and the
         * contact log. Both start empty: the Care Queue keeps generating its
         * items from attendance and creates the matching task rows on the
         * first reconciliation, so an upgrade never duplicates anything.
         */
        val MIGRATION_5_6: Migration = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `follow_up_tasks` (" +
                        "`uuid` TEXT NOT NULL, `personUuid` TEXT NOT NULL, `kind` TEXT NOT NULL, " +
                        "`status` TEXT NOT NULL, `dueEpochDay` INTEGER, `assignedTo` TEXT NOT NULL, " +
                        "`note` TEXT NOT NULL, `outcome` TEXT, `auto` INTEGER NOT NULL, " +
                        "`createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL, " +
                        "`updatedByDevice` TEXT NOT NULL, `versionVector` TEXT NOT NULL, " +
                        "`deletedAt` INTEGER, PRIMARY KEY(`uuid`), " +
                        "FOREIGN KEY(`personUuid`) REFERENCES `people`(`uuid`) " +
                        "ON UPDATE NO ACTION ON DELETE NO ACTION )"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_follow_up_tasks_personUuid` " +
                        "ON `follow_up_tasks` (`personUuid`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_follow_up_tasks_status` " +
                        "ON `follow_up_tasks` (`status`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_follow_up_tasks_dueEpochDay` " +
                        "ON `follow_up_tasks` (`dueEpochDay`)"
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `contact_logs` (" +
                        "`uuid` TEXT NOT NULL, `personUuid` TEXT NOT NULL, `taskUuid` TEXT, " +
                        "`at` INTEGER NOT NULL, `method` TEXT NOT NULL, `summary` TEXT NOT NULL, " +
                        "`nextStep` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, " +
                        "`updatedAt` INTEGER NOT NULL, `updatedByDevice` TEXT NOT NULL, " +
                        "`versionVector` TEXT NOT NULL, `deletedAt` INTEGER, " +
                        "PRIMARY KEY(`uuid`), " +
                        "FOREIGN KEY(`personUuid`) REFERENCES `people`(`uuid`) " +
                        "ON UPDATE NO ACTION ON DELETE NO ACTION )"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_contact_logs_personUuid` " +
                        "ON `contact_logs` (`personUuid`)"
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_contact_logs_taskUuid` " +
                        "ON `contact_logs` (`taskUuid`)"
                )
            }
        }

        /**
         * v6 -> v7 (Member 360). People gain an optional preferred name
         * (nickname). It starts NULL: every existing person reads exactly as
         * before and falls back to their full name.
         */
        val MIGRATION_6_7: Migration = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `people` ADD COLUMN `preferredName` TEXT")
            }
        }

        internal fun createV3Tables(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `locations` (
                    `uuid` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `isMainChurch` INTEGER NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    `updatedByDevice` TEXT NOT NULL,
                    `versionVector` TEXT NOT NULL,
                    `deletedAt` INTEGER,
                    PRIMARY KEY(`uuid`)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_locations_name` ON `locations` (`name`)")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `gathering_types` (
                    `uuid` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `isSundayService` INTEGER NOT NULL,
                    `sortOrder` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    `updatedByDevice` TEXT NOT NULL,
                    `versionVector` TEXT NOT NULL,
                    `deletedAt` INTEGER,
                    PRIMARY KEY(`uuid`)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_gathering_types_name` ON `gathering_types` (`name`)")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `people` (
                    `uuid` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `phone` TEXT NOT NULL,
                    `birthdateEpochDay` INTEGER,
                    `manualAge` INTEGER,
                    `gender` TEXT,
                    `profile` TEXT NOT NULL,
                    `secondaryProfile` TEXT,
                    `status` TEXT NOT NULL,
                    `homeLocationUuid` TEXT,
                    `notes` TEXT NOT NULL,
                    `isArchived` INTEGER NOT NULL,
                    `archivedAt` INTEGER,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    `updatedByDevice` TEXT NOT NULL,
                    `versionVector` TEXT NOT NULL,
                    `deletedAt` INTEGER,
                    `mergedIntoUuid` TEXT,
                    PRIMARY KEY(`uuid`)
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_people_name` ON `people` (`name`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_people_homeLocationUuid` ON `people` (`homeLocationUuid`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_people_status` ON `people` (`status`)")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `person_qr_tokens` (
                    `token` TEXT NOT NULL,
                    `personUuid` TEXT NOT NULL,
                    `isPrimary` INTEGER NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    `updatedByDevice` TEXT NOT NULL,
                    `versionVector` TEXT NOT NULL,
                    `deletedAt` INTEGER,
                    PRIMARY KEY(`token`),
                    FOREIGN KEY(`personUuid`) REFERENCES `people`(`uuid`) ON UPDATE NO ACTION ON DELETE NO ACTION
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_person_qr_tokens_personUuid` ON `person_qr_tokens` (`personUuid`)")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `gatherings` (
                    `uuid` TEXT NOT NULL,
                    `typeUuid` TEXT NOT NULL,
                    `locationUuid` TEXT NOT NULL,
                    `dateEpochDay` INTEGER NOT NULL,
                    `timeMinutes` INTEGER,
                    `title` TEXT NOT NULL,
                    `notes` TEXT NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    `updatedByDevice` TEXT NOT NULL,
                    `versionVector` TEXT NOT NULL,
                    `deletedAt` INTEGER,
                    PRIMARY KEY(`uuid`),
                    FOREIGN KEY(`typeUuid`) REFERENCES `gathering_types`(`uuid`) ON UPDATE NO ACTION ON DELETE NO ACTION,
                    FOREIGN KEY(`locationUuid`) REFERENCES `locations`(`uuid`) ON UPDATE NO ACTION ON DELETE NO ACTION
                )
                """.trimIndent()
            )
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_gatherings_locationUuid_dateEpochDay` ON `gatherings` (`locationUuid`, `dateEpochDay`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_gatherings_dateEpochDay` ON `gatherings` (`dateEpochDay`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_gatherings_typeUuid` ON `gatherings` (`typeUuid`)")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `report_presets` (
                    `uuid` TEXT NOT NULL,
                    `name` TEXT NOT NULL,
                    `specJson` TEXT NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    PRIMARY KEY(`uuid`)
                )
                """.trimIndent()
            )
        }

        internal fun seedDefaults(db: SupportSQLiteDatabase, now: Long) {
            val vv = VersionVector.encode(mapOf(LEGACY_DEVICE_ID to 1L))
            db.execSQL(
                "INSERT OR IGNORE INTO locations (uuid,name,isMainChurch,sortOrder,createdAt,updatedAt,updatedByDevice,versionVector,deletedAt) VALUES (?,?,?,?,?,?,?,?,NULL)",
                arrayOf<Any>(SyncIds.mainChurchUuid, "Main Church", 1, 0, now, now, LEGACY_DEVICE_ID, vv)
            )
            db.execSQL(
                "INSERT OR IGNORE INTO locations (uuid,name,isMainChurch,sortOrder,createdAt,updatedAt,updatedByDevice,versionVector,deletedAt) VALUES (?,?,?,?,?,?,?,?,NULL)",
                arrayOf<Any>(SyncIds.topasSogodUuid, "Topas Sogod", 0, 1, now, now, LEGACY_DEVICE_ID, vv)
            )
            db.execSQL(
                "INSERT OR IGNORE INTO locations (uuid,name,isMainChurch,sortOrder,createdAt,updatedAt,updatedByDevice,versionVector,deletedAt) VALUES (?,?,?,?,?,?,?,?,NULL)",
                arrayOf<Any>(SyncIds.stoDomingoUuid, "Sto. Domingo", 0, 2, now, now, LEGACY_DEVICE_ID, vv)
            )
            db.execSQL(
                "INSERT OR IGNORE INTO locations (uuid,name,isMainChurch,sortOrder,createdAt,updatedAt,updatedByDevice,versionVector,deletedAt) VALUES (?,?,?,?,?,?,?,?,NULL)",
                arrayOf<Any>(SyncIds.dolorosaUuid, "Dolorosa", 0, 3, now, now, LEGACY_DEVICE_ID, vv)
            )
            for (type in GatheringType.defaults(now)) {
                db.execSQL(
                    "INSERT OR IGNORE INTO gathering_types (uuid,name,isSundayService,sortOrder,createdAt,updatedAt,updatedByDevice,versionVector,deletedAt) VALUES (?,?,?,?,?,?,?,?,NULL)",
                    arrayOf<Any>(
                        type.uuid, type.name, if (type.isSundayService) 1 else 0, type.sortOrder,
                        type.createdAt, type.updatedAt, LEGACY_DEVICE_ID, vv
                    )
                )
            }
        }

        private fun migrateMembersAndTokens(db: SupportSQLiteDatabase, now: Long) {
            val vv = VersionVector.encode(mapOf(LEGACY_DEVICE_ID to 1L))
            // personUuid per old member id, kept in a temp table.
            db.execSQL("DROP TABLE IF EXISTS `_v3_person_map`")
            db.execSQL("CREATE TEMP TABLE `_v3_person_map` (`oldId` INTEGER PRIMARY KEY, `personUuid` TEXT NOT NULL)")

            db.query(
                """
                SELECT id, name, phone, birthdateEpochDay, manualAge, gender, profile,
                       secondaryProfile, qrToken, notes, isArchived, createdAt, updatedAt, archivedAt
                FROM members ORDER BY id ASC
                """.trimIndent()
            ).use { cursor ->
                while (cursor.moveToNext()) {
                    val oldId = cursor.getLong(0)
                    val personUuid = SyncIds.newUuid()
                    db.execSQL(
                        "INSERT OR IGNORE INTO `_v3_person_map` (oldId, personUuid) VALUES (?,?)",
                        arrayOf<Any>(oldId, personUuid)
                    )
                    val name = cursor.getString(1) ?: ""
                    val phone = cursor.getString(2) ?: ""
                    val birthdate = if (cursor.isNull(3)) null else cursor.getLong(3)
                    val manualAge = if (cursor.isNull(4)) null else cursor.getInt(4)
                    val gender = if (cursor.isNull(5)) null else cursor.getString(5)
                    val profile = cursor.getString(6) ?: Profile.FT.code
                    val secondary = if (cursor.isNull(7)) null else cursor.getString(7)
                    val token = if (cursor.isNull(8)) null else cursor.getString(8)
                    val notes = cursor.getString(9) ?: ""
                    val archived = cursor.getInt(10)
                    val createdAt = cursor.getLong(11)
                    val updatedAt = cursor.getLong(12)
                    val archivedAt = if (cursor.isNull(13)) null else cursor.getLong(13)
                    db.execSQL(
                        """
                        INSERT OR IGNORE INTO people
                        (uuid,name,phone,birthdateEpochDay,manualAge,gender,profile,secondaryProfile,
                         status,homeLocationUuid,notes,isArchived,archivedAt,createdAt,updatedAt,
                         updatedByDevice,versionVector,deletedAt,mergedIntoUuid)
                        VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,?,NULL,NULL)
                        """.trimIndent(),
                        arrayOf<Any?>(
                            personUuid, name, phone, birthdate, manualAge, gender, profile, secondary,
                            PersonStatus.MEMBER.name, SyncIds.mainChurchUuid, notes, archived, archivedAt,
                            createdAt, updatedAt, LEGACY_DEVICE_ID, vv
                        )
                    )
                    if (!token.isNullOrBlank() && QrTokens.validTokenOrNull(token) != null) {
                        db.execSQL(
                            """
                            INSERT OR IGNORE INTO person_qr_tokens
                            (token,personUuid,isPrimary,createdAt,updatedAt,updatedByDevice,versionVector,deletedAt)
                            VALUES (?,?,?,?,?,?,?,NULL)
                            """.trimIndent(),
                            arrayOf<Any>(token, personUuid, 1, createdAt, updatedAt, LEGACY_DEVICE_ID, vv)
                        )
                    }
                }
            }
            // Temporary map is dropped after attendance migration.
            @Suppress("UNUSED_VARIABLE") val unusedNow = now
        }

        private fun migrateAttendance(db: SupportSQLiteDatabase, now: Long) {
            // NOTE: this recreates the attendance table. The old table name
            // `attendance` is reused, so rename it first.
            db.execSQL("ALTER TABLE attendance RENAME TO `_v2_attendance`")
            db.execSQL(
                """
                CREATE TABLE IF NOT EXISTS `attendance` (
                    `uuid` TEXT NOT NULL,
                    `personUuid` TEXT NOT NULL,
                    `gatheringUuid` TEXT NOT NULL,
                    `role` TEXT NOT NULL,
                    `createdAt` INTEGER NOT NULL,
                    `updatedAt` INTEGER NOT NULL,
                    `updatedByDevice` TEXT NOT NULL,
                    `versionVector` TEXT NOT NULL,
                    `deletedAt` INTEGER,
                    PRIMARY KEY(`uuid`),
                    FOREIGN KEY(`personUuid`) REFERENCES `people`(`uuid`) ON UPDATE NO ACTION ON DELETE NO ACTION,
                    FOREIGN KEY(`gatheringUuid`) REFERENCES `gatherings`(`uuid`) ON UPDATE NO ACTION ON DELETE NO ACTION
                )
                """.trimIndent()
            )
            db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS `index_attendance_personUuid_gatheringUuid` ON `attendance` (`personUuid`, `gatheringUuid`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_attendance_gatheringUuid_deletedAt` ON `attendance` (`gatheringUuid`, `deletedAt`)")
            db.execSQL("CREATE INDEX IF NOT EXISTS `index_attendance_personUuid` ON `attendance` (`personUuid`)")

            val vv = VersionVector.encode(mapOf(LEGACY_DEVICE_ID to 1L))
            val gatheringByDate = mutableMapOf<Long, String>()
            db.query("SELECT DISTINCT dateEpochDay FROM `_v2_attendance` ORDER BY dateEpochDay ASC").use { cursor ->
                while (cursor.moveToNext()) {
                    val date = cursor.getLong(0)
                    val uuid = SyncIds.sundayGatheringUuid(SyncIds.mainChurchUuid, date)
                    gatheringByDate[date] = uuid
                    db.execSQL(
                        """
                        INSERT OR IGNORE INTO gatherings
                        (uuid,typeUuid,locationUuid,dateEpochDay,timeMinutes,title,notes,createdAt,updatedAt,updatedByDevice,versionVector,deletedAt)
                        VALUES (?,?,?,?,NULL,?,?,?,?,?,?,NULL)
                        """.trimIndent(),
                        arrayOf<Any>(
                            uuid, SyncIds.sundayServiceTypeUuid, SyncIds.mainChurchUuid, date,
                            "Sunday Service", "", now, now, LEGACY_DEVICE_ID, vv
                        )
                    )
                }
            }
            db.query("SELECT memberId, dateEpochDay FROM `_v2_attendance` ORDER BY memberId ASC, dateEpochDay ASC").use { cursor ->
                while (cursor.moveToNext()) {
                    val oldId = cursor.getLong(0)
                    val date = cursor.getLong(1)
                    val personUuid = queryPersonUuid(db, oldId) ?: continue
                    val gatheringUuid = gatheringByDate[date] ?: continue
                    val attendanceUuid = SyncIds.attendanceUuid(personUuid, gatheringUuid)
                    db.execSQL(
                        """
                        INSERT OR IGNORE INTO attendance
                        (uuid,personUuid,gatheringUuid,role,createdAt,updatedAt,updatedByDevice,versionVector,deletedAt)
                        VALUES (?,?,?,?,?,?,?,?,NULL)
                        """.trimIndent(),
                        arrayOf<Any>(
                            attendanceUuid, personUuid, gatheringUuid,
                            AttendanceRole.ATTENDEE.name, now, now, LEGACY_DEVICE_ID, vv
                        )
                    )
                }
            }
            db.execSQL("DROP TABLE IF EXISTS `_v2_attendance`")
            db.execSQL("DROP TABLE IF EXISTS `_v3_person_map`")
        }

        private fun queryPersonUuid(db: SupportSQLiteDatabase, oldId: Long): String? {
            db.query(
                "SELECT personUuid FROM `_v3_person_map` WHERE oldId = ?",
                arrayOf<Any>(oldId)
            ).use { cursor ->
                return if (cursor.moveToFirst()) cursor.getString(0) else null
            }
        }
    }
}
