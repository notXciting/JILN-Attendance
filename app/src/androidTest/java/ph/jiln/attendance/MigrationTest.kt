package ph.jiln.attendance

import androidx.room.testing.MigrationTestHelper
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import ph.jiln.attendance.data.JilnDatabase
import ph.jiln.attendance.data.SyncIds
import java.time.LocalDate

/**
 * R1: the real 1→2→3 upgrade with realistic old data.
 *
 * The v1/v2 schemas are the ones exported from the code at tags v1.1.1 and
 * v2.1.0 (`app/schemas/.../1.json`, `2.json`), so the old tables are exactly
 * what shipped, not remembered ones.
 */
@RunWith(AndroidJUnit4::class)
class MigrationTest {

    private val testDb = "migration-test.db"
    private val qrToken = "B".repeat(22)

    @get:Rule
    val helper: MigrationTestHelper = MigrationTestHelper(
        InstrumentationRegistry.getInstrumentation(),
        JilnDatabase::class.java
    )

    private fun date(month: Int, day: Int) = LocalDate.of(2026, month, day)

    @Test
    fun migrate1To2To3KeepsRealisticOldData() {
        // ---- v1 database with data an old install really could hold ----
        var db = helper.createDatabase(testDb, 1)
        fun insertMember(
            id: Int, name: String, phone: String, birthdate: LocalDate?, manualAge: Int?,
            gender: String?, profile: String, notes: String, archived: Boolean,
            createdAt: Long, updatedAt: Long, archivedAt: Long?
        ) {
            db.execSQL(
                "INSERT INTO members (id,name,phone,birthdateEpochDay,manualAge,gender,profile," +
                    "notes,isArchived,createdAt,updatedAt,archivedAt) VALUES (?,?,?,?,?,?,?,?,?,?,?,?)",
                arrayOf(
                    id, name, phone, birthdate?.toEpochDay(), manualAge, gender, profile,
                    notes, if (archived) 1 else 0, createdAt, updatedAt, archivedAt
                )
            )
        }
        insertMember(1, "Ana Reyes", "0917 111 2222", LocalDate.of(1990, 6, 15), null, "FEMALE", "W", "choir", false, 1_000L, 1_000L, null)
        insertMember(2, "Ben Cruz", "0917 333 4444", null, 40, "MALE", "M", "", false, 2_000L, 2_000L, null)
        insertMember(3, "Cora Kid", "", LocalDate.of(2018, 3, 9), null, null, "KIDS", "", false, 3_000L, 3_000L, null)
        insertMember(4, "Dan Youth", "", null, 16, "MALE", "KKB", "", false, 4_000L, 4_000L, null)
        insertMember(5, "Eve Young", "", null, null, null, "YA", "", false, 5_000L, 5_000L, null)
        insertMember(6, "Old Archived", "", null, 55, "MALE", "M", "", true, 6_000L, 6_000L, 900L)

        val v1Marks = listOf(
            1 to date(12, 6), 1 to date(12, 13),
            2 to date(12, 6), 2 to date(12, 20),
            3 to date(12, 6), 4 to date(12, 13),
            5 to date(12, 20), 6 to date(12, 6)
        )
        for ((memberId, day) in v1Marks) {
            db.execSQL(
                "INSERT INTO attendance (memberId,dateEpochDay) VALUES (?,?)",
                arrayOf(memberId, day.toEpochDay())
            )
        }
        db.close()

        // ---- 1 → 2 (secondary profile + QR token columns) ----
        db = helper.runMigrationsAndValidate(testDb, 2, true, JilnDatabase.MIGRATION_1_2)
        db.execSQL("UPDATE members SET secondaryProfile='FT' WHERE id=1")
        db.execSQL("UPDATE members SET qrToken=? WHERE id=2", arrayOf(qrToken))
        db.execSQL(
            "INSERT INTO attendance (memberId,dateEpochDay) VALUES (?,?)",
            arrayOf(1, date(12, 20).toEpochDay())
        )
        db.close()

        // ---- 2 → 3 (locations, gatherings, people, tokens) ----
        db = helper.runMigrationsAndValidate(testDb, 3, true, JilnDatabase.MIGRATION_2_3)

        fun queryOne(sql: String): String? = db.query(sql).use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }

        // Everyone survived exactly once, and the old table is gone.
        assertEquals(6, queryOne("SELECT COUNT(*) FROM people")!!.toInt())
        assertEquals(0, queryOne("SELECT COUNT(*) FROM sqlite_master WHERE name='members'")!!.toInt())

        // Printed QR token strings are preserved verbatim on the right person.
        assertEquals(
            qrToken,
            queryOne(
                "SELECT t.token FROM person_qr_tokens t JOIN people p ON p.uuid=t.personUuid " +
                    "WHERE p.name='Ben Cruz'"
            )
        )
        assertEquals(
            "FT",
            queryOne("SELECT p.secondaryProfile FROM people p WHERE p.name='Ana Reyes'")
        )

        // Old attendance is preserved: 8 v1 rows + 1 added in v2, each
        // pointing at a real person and a real Sunday gathering.
        assertEquals(9, queryOne("SELECT COUNT(*) FROM attendance")!!.toInt())
        assertEquals(
            0,
            queryOne(
                "SELECT COUNT(*) FROM attendance a " +
                    "LEFT JOIN people p ON p.uuid=a.personUuid " +
                    "LEFT JOIN gatherings g ON g.uuid=a.gatheringUuid " +
                    "WHERE p.uuid IS NULL OR g.uuid IS NULL"
            )!!.toInt()
        )
        // Three distinct old dates -> three canonical Sunday gatherings.
        assertEquals(3, queryOne("SELECT COUNT(*) FROM gatherings")!!.toInt())
        assertEquals(
            3,
            queryOne("SELECT COUNT(DISTINCT dateEpochDay) FROM gatherings")!!.toInt()
        )
        // Ana has her original two marks plus the v2 one.
        assertEquals(
            3,
            queryOne(
                "SELECT COUNT(*) FROM attendance a JOIN people p ON p.uuid=a.personUuid " +
                    "WHERE p.name='Ana Reyes'"
            )!!.toInt()
        )

        // Seeded scaffolding and defaults.
        assertEquals(4, queryOne("SELECT COUNT(*) FROM locations")!!.toInt())
        assertEquals(6, queryOne("SELECT COUNT(*) FROM gathering_types")!!.toInt())
        assertEquals(
            SyncIds.mainChurchUuid,
            queryOne("SELECT homeLocationUuid FROM people WHERE name='Ana Reyes'")
        )
        assertEquals(
            SyncIds.sundayServiceTypeUuid,
            queryOne("SELECT typeUuid FROM gatherings LIMIT 1")
        )
        // Archived state and notes carry over.
        assertEquals("1", queryOne("SELECT isArchived FROM people WHERE name='Old Archived'"))
        assertEquals("choir", queryOne("SELECT notes FROM people WHERE name='Ana Reyes'"))
        // Profile checks are unchanged by the migration.
        assertEquals("W", queryOne("SELECT profile FROM people WHERE name='Ana Reyes'"))
        assertNull(queryOne("SELECT deletedAt FROM people WHERE name='Ana Reyes'"))
        assertTrue(db.isOpen)
        db.close()

        // ---- 3 â†’ 4 (Attendance 2.0: status, checkedInAt, method, note, walk-ins) ----
        db = helper.runMigrationsAndValidate(testDb, 4, true, JilnDatabase.MIGRATION_3_4)
        // Old marks read as present and manual, with no note yet.
        assertEquals(
            9,
            queryOne("SELECT COUNT(*) FROM attendance WHERE status='PRESENT' AND method='MANUAL'")!!.toInt()
        )
        assertNull(queryOne("SELECT checkedInAt FROM attendance LIMIT 1"))
        assertNull(queryOne("SELECT note FROM attendance LIMIT 1"))
        assertEquals("0", queryOne("SELECT walkInCount FROM gatherings LIMIT 1"))
        db.close()

        // ---- 4 â†’ 5 (Scanner 2.0: card expiry and purpose) ----
        db = helper.runMigrationsAndValidate(testDb, 5, true, JilnDatabase.MIGRATION_4_5)
        // Every card printed before 5.0 keeps working: no expiry, no purpose.
        assertEquals(
            1,
            queryOne(
                "SELECT COUNT(*) FROM person_qr_tokens WHERE token='$qrToken' " +
                    "AND expiresAt IS NULL AND purpose IS NULL AND deletedAt IS NULL"
            )!!.toInt()
        )
        assertTrue(db.isOpen)
        db.close()

        // ---- 5 -> 6 (Care Queue: follow-up tasks and contact log) ----
        db = helper.runMigrationsAndValidate(testDb, 6, true, JilnDatabase.MIGRATION_5_6)
        // Both tables start empty; nothing from before the upgrade is invented.
        assertEquals("0", queryOne("SELECT COUNT(*) FROM follow_up_tasks"))
        assertEquals("0", queryOne("SELECT COUNT(*) FROM contact_logs"))
        // A task can be written for the member migrated from v1.
        val personUuid = queryOne("SELECT uuid FROM people WHERE name='Ana Reyes'")!!
        db.execSQL(
            "INSERT INTO follow_up_tasks (uuid, personUuid, kind, status, dueEpochDay, assignedTo, note, " +
                "outcome, auto, createdAt, updatedAt, updatedByDevice, versionVector, deletedAt) " +
                "VALUES ('t-1', '$personUuid', 'CUSTOM', 'OPEN', NULL, '', 'Call about transport', NULL, 0, 1, 1, 'dev', '{}', NULL)"
        )
        assertEquals(
            "Call about transport",
            queryOne("SELECT note FROM follow_up_tasks WHERE uuid='t-1'")
        )
        db.execSQL(
            "INSERT INTO contact_logs (uuid, personUuid, taskUuid, at, method, summary, nextStep, " +
                "createdAt, updatedAt, updatedByDevice, versionVector, deletedAt) " +
                "VALUES ('c-1', '$personUuid', 't-1', 5, 'CALL', 'Prayed together', 'Visit next week', 5, 5, 'dev', '{}', NULL)"
        )
        assertEquals(
            "CALL",
            queryOne("SELECT method FROM contact_logs WHERE uuid='c-1'")
        )
        assertTrue(db.isOpen)
        db.close()
    }
}
