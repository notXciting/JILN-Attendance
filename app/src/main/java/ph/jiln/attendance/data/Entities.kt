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

    /** Guest checks may appear either as the primary profile or as the only secondary profile. */
    val isGuest: Boolean get() = this == FT || this == VISIT

    /** Age-band profiles are primary-only; they can never be the secondary check. */
    val isAgeBand: Boolean get() = !isGuest

    companion object {
        fun fromCode(code: String): Profile = entries.firstOrNull { it.code == code } ?: FT
    }
}

enum class Gender(val label: String) {
    MALE("Male"),
    FEMALE("Female")
}

@Entity(
    tableName = "members",
    indices = [
        Index(value = ["name"]),
        Index(value = ["qrToken"], unique = true)
    ]
)
data class Member(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val phone: String = "",
    /** Epoch day of birthdate, or null when unknown. */
    val birthdateEpochDay: Long? = null,
    /** Used only when the birthdate is unknown. */
    val manualAge: Int? = null,
    val gender: String? = null,
    val profile: String = Profile.FT.code,
    /** Optional second check; only FT/VISIT, and only beside an age-band primary. */
    val secondaryProfile: String? = null,
    /** Random offline QR credential (never the database id); null until assigned. */
    val qrToken: String? = null,
    val notes: String = "",
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val archivedAt: Long? = null
) {
    val profileEnum: Profile get() = Profile.fromCode(profile)

    /** Sanitized secondary check: FT/VISIT only, and never a repeat of the primary. */
    val secondaryProfileEnum: Profile?
        get() {
            val code = secondaryProfile?.trim()?.uppercase() ?: return null
            val parsed = Profile.entries.firstOrNull { it.code == code } ?: return null
            return if (parsed.isGuest && parsed != profileEnum) parsed else null
        }

    /** Primary first, then the optional FT/VISIT second check. */
    val allProfileEnums: List<Profile>
        get() = listOfNotNull(profileEnum, secondaryProfileEnum)

    fun hasProfile(profile: Profile): Boolean =
        profileEnum == profile || secondaryProfileEnum == profile

    /** Display form used in lists/reports, e.g. "YA + FT". */
    val profileDisplayCode: String
        get() = allProfileEnums.joinToString(" + ") { it.code }

    val genderEnum: Gender? get() = gender?.let { runCatching { Gender.valueOf(it) }.getOrNull() }
}

@Entity(
    tableName = "attendance",
    foreignKeys = [
        ForeignKey(
            entity = Member::class,
            parentColumns = ["id"],
            childColumns = ["memberId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [
        Index(value = ["memberId", "dateEpochDay"], unique = true),
        Index(value = ["dateEpochDay"])
    ]
)
data class AttendanceRecord(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val memberId: Long,
    /** Epoch day of the Sunday service. */
    val dateEpochDay: Long
)

@Dao
interface MemberDao {
    @Query("SELECT * FROM members ORDER BY LOWER(name) ASC")
    fun observeAll(): Flow<List<Member>>

    @Query("SELECT * FROM members ORDER BY LOWER(name) ASC")
    suspend fun getAllOnce(): List<Member>

    @Query("SELECT * FROM members WHERE id = :id")
    fun observeById(id: Long): Flow<Member?>

    @Query("SELECT * FROM members WHERE id = :id")
    suspend fun getById(id: Long): Member?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(member: Member): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(members: List<Member>)

    @Update
    suspend fun update(member: Member)

    @Query(
        "UPDATE members SET isArchived = :archived, archivedAt = :archivedAt, " +
            "updatedAt = :updatedAt WHERE id = :id"
    )
    suspend fun setArchived(id: Long, archived: Boolean, archivedAt: Long?, updatedAt: Long)

    @Query("DELETE FROM members WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM members")
    suspend fun deleteAll()

    @Query(
        "SELECT * FROM members WHERE LOWER(name) = LOWER(:name) AND id != :excludeId LIMIT 1"
    )
    suspend fun findDuplicate(name: String, excludeId: Long): Member?

    @Query("SELECT * FROM members WHERE qrToken = :token LIMIT 1")
    suspend fun findByQrToken(token: String): Member?

    @Query("SELECT * FROM members WHERE qrToken = :token AND id != :excludeId LIMIT 1")
    suspend fun findByQrTokenExcluding(token: String, excludeId: Long): Member?
}

@Dao
interface AttendanceDao {
    @Query("SELECT * FROM attendance ORDER BY dateEpochDay ASC")
    fun observeAll(): Flow<List<AttendanceRecord>>

    @Query("SELECT * FROM attendance ORDER BY dateEpochDay ASC")
    suspend fun getAllOnce(): List<AttendanceRecord>

    @Query("SELECT * FROM attendance WHERE dateEpochDay = :dateEpochDay")
    fun observeByDate(dateEpochDay: Long): Flow<List<AttendanceRecord>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: AttendanceRecord): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(records: List<AttendanceRecord>)

    /**
     * QR scan insert: returns the new row id, or -1 when the member was
     * already marked for that Sunday (unique member+date index). Never
     * toggles an existing mark off.
     */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIfAbsent(record: AttendanceRecord): Long

    @Query("DELETE FROM attendance WHERE memberId = :memberId AND dateEpochDay = :dateEpochDay")
    suspend fun delete(memberId: Long, dateEpochDay: Long)

    @Query("DELETE FROM attendance WHERE dateEpochDay = :dateEpochDay")
    suspend fun deleteByDate(dateEpochDay: Long)

    @Query("DELETE FROM attendance")
    suspend fun deleteAll()
}

@Database(
    entities = [Member::class, AttendanceRecord::class],
    version = 2,
    exportSchema = false
)
abstract class JilnDatabase : RoomDatabase() {
    abstract fun memberDao(): MemberDao
    abstract fun attendanceDao(): AttendanceDao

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
    }
}
