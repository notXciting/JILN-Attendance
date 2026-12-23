package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ph.jiln.attendance.data.DbSafetyCopier
import java.io.File
import java.time.LocalDateTime

/** R3: pre-migration database safety copy, tested without Android. */
class DbSafetyCopierTest {

    @get:Rule
    val temp = TemporaryFolder()

    private val now = LocalDateTime.of(2026, 12, 23, 10, 30, 15)

    private fun writeDb(bytes: String = "database-bytes"): File =
        temp.newFile("jiln_attendance.db").apply { writeText(bytes) }

    private fun backupRoot(): File = temp.newFolder("db_migration_backups")

    @Test
    fun noDatabaseMeansNothingToCopy() {
        val result = DbSafetyCopier.copyIfNeeded(
            dbFile = File(temp.root, "missing.db"),
            backupRoot = backupRoot(),
            currentSchemaVersion = 3,
            readVersion = { 2 },
            now = now
        )
        assertFalse(result.copied)
        assertNull(result.directory)
        assertEquals("no existing database", result.reason)
    }

    @Test
    fun unreadableDatabaseVersionMeansNothingToCopy() {
        val result = DbSafetyCopier.copyIfNeeded(
            dbFile = writeDb(),
            backupRoot = backupRoot(),
            currentSchemaVersion = 3,
            readVersion = { null },
            now = now
        )
        assertFalse(result.copied)
        assertEquals("database unreadable", result.reason)
    }

    @Test
    fun currentOrNewerSchemaIsSkipped() {
        val db = writeDb()
        val root = backupRoot()
        for (version in listOf(3, 4)) {
            val result = DbSafetyCopier.copyIfNeeded(
                dbFile = db, backupRoot = root, currentSchemaVersion = 3,
                readVersion = { version }, now = now
            )
            assertFalse(result.copied)
            assertTrue(result.reason!!.contains("already at schema v$version"))
        }
        assertEquals(0, root.listFiles()!!.size)
    }

    @Test
    fun olderSchemaCopiesDatabaseAndSidecarsWithInfoFile() {
        val db = writeDb("db-content")
        File(db.parentFile, "${DbSafetyCopier.DB_FILE_NAME}-wal").writeText("wal-content")
        File(db.parentFile, "${DbSafetyCopier.DB_FILE_NAME}-shm").writeText("shm-content")
        val root = backupRoot()

        val result = DbSafetyCopier.copyIfNeeded(
            dbFile = db, backupRoot = root, currentSchemaVersion = 3,
            readVersion = { 2 }, now = now
        )

        assertTrue(result.copied)
        val dir = result.directory!!
        assertNotNull(dir)
        assertEquals("jiln_attendance_v2_2026-12-23_103015", dir.name)
        assertEquals("db-content", File(dir, DbSafetyCopier.DB_FILE_NAME).readText())
        assertEquals("wal-content", File(dir, "${DbSafetyCopier.DB_FILE_NAME}-wal").readText())
        assertEquals("shm-content", File(dir, "${DbSafetyCopier.DB_FILE_NAME}-shm").readText())
        assertTrue(File(dir, "migration-info.txt").readText().contains("v2"))
    }

    @Test
    fun missingSidecarsAreNotInvented() {
        val db = writeDb()
        val result = DbSafetyCopier.copyIfNeeded(
            dbFile = db, backupRoot = backupRoot(), currentSchemaVersion = 3,
            readVersion = { 1 }, now = now
        )
        val names = result.directory!!.listFiles()!!.map { it.name }.toSet()
        assertEquals(setOf(DbSafetyCopier.DB_FILE_NAME, "migration-info.txt"), names)
    }

    @Test
    fun keepsOnlyTheNewestCopies() {
        val root = backupRoot()
        for (stamp in listOf("2020-01-01_000000", "2021-01-01_000000", "2022-01-01_000000")) {
            File(root, "jiln_attendance_v1_$stamp").mkdirs()
        }
        val result = DbSafetyCopier.copyIfNeeded(
            dbFile = writeDb(), backupRoot = root, currentSchemaVersion = 3,
            readVersion = { 2 }, now = now, keepCopies = 3
        )
        val kept = root.listFiles()!!.map { it.name }.sorted()
        assertEquals(3, kept.size)
        assertTrue(kept.contains(result.directory!!.name))
        // The oldest folder was pruned.
        assertFalse(kept.contains("jiln_attendance_v1_2020-01-01_000000"))
    }

    @Test
    fun failedCopyThrowsAndLeavesNoPartialFolder() {
        val root = temp.newFile("blocked-root") // a file, so no folder can be created under it
        try {
            DbSafetyCopier.copyIfNeeded(
                dbFile = writeDb(), backupRoot = root, currentSchemaVersion = 3,
                readVersion = { 2 }, now = now
            )
            fail("expected IllegalStateException")
        } catch (e: IllegalStateException) {
            assertTrue(e.message!!.contains("safety copy"))
            assertTrue(e.message!!.contains("data is unchanged"))
        }
        assertTrue(root.isFile)
    }
}
