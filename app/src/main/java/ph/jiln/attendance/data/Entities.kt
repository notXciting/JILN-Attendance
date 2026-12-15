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
    indices = [Index(value = ["name"])]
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
    val notes: String = "",
    val isArchived: Boolean = false,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val archivedAt: Long? = null
) {
    val profileEnum: Profile get() = Profile.fromCode(profile)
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

    @Query("DELETE FROM attendance WHERE memberId = :memberId AND dateEpochDay = :dateEpochDay")
    suspend fun delete(memberId: Long, dateEpochDay: Long)

    @Query("DELETE FROM attendance WHERE dateEpochDay = :dateEpochDay")
    suspend fun deleteByDate(dateEpochDay: Long)

    @Query("DELETE FROM attendance")
    suspend fun deleteAll()
}

@Database(
    entities = [Member::class, AttendanceRecord::class],
    version = 1,
    exportSchema = false
)
abstract class JilnDatabase : RoomDatabase() {
    abstract fun memberDao(): MemberDao
    abstract fun attendanceDao(): AttendanceDao
}
