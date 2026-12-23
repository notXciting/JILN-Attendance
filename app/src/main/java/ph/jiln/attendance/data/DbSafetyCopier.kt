package ph.jiln.attendance.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

/**
 * Before Room is opened for the v2 → v3 migration, copy the old database
 * (plus WAL/SHM sidecars) into internal storage. If the copy cannot be
 * completed the migration must not proceed.
 *
 * Only copies when the on-disk user_version is older than the current
 * schema version. Fresh installs and already-migrated databases are a noop.
 *
 * The decision/file logic is a pure function ([copyIfNeeded]) so it can be
 * unit-tested on the JVM; [copyBeforeMigrationIfNeeded] is the Android wrapper
 * that supplies the real database path, storage dir and SQLite version read.
 */
object DbSafetyCopier {

    const val DB_FILE_NAME = "jiln_attendance.db"
    const val BACKUP_DIR_NAME = "db_migration_backups"
    const val KEEP_COPIES = 3

    private val timestampFmt: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")

    data class CopyResult(
        val copied: Boolean,
        val directory: File? = null,
        val reason: String? = null
    )

    /**
     * Android wrapper around [copyIfNeeded].
     *
     * @return copied=true with directory when a pre-migration copy was made,
     * copied=false with a reason when there was nothing to copy.
     * Throws IllegalStateException when a copy was needed but failed.
     */
    fun copyBeforeMigrationIfNeeded(
        context: Context,
        currentSchemaVersion: Int = 3
    ): CopyResult = copyIfNeeded(
        dbFile = context.getDatabasePath(DB_FILE_NAME),
        backupRoot = File(context.filesDir, BACKUP_DIR_NAME),
        currentSchemaVersion = currentSchemaVersion,
        readVersion = ::readUserVersion,
        now = LocalDateTime.now()
    )

    /**
     * Pure decision + copy logic: copies [dbFile] and its `-wal`/`-shm`
     * sidecars into a new timestamped folder under [backupRoot] only when
     * [readVersion] reports a schema older than [currentSchemaVersion].
     * Keeps the newest [keepCopies] folders.
     */
    internal fun copyIfNeeded(
        dbFile: File,
        backupRoot: File,
        currentSchemaVersion: Int,
        readVersion: (File) -> Int?,
        now: LocalDateTime,
        keepCopies: Int = KEEP_COPIES
    ): CopyResult {
        if (!dbFile.exists()) return CopyResult(copied = false, reason = "no existing database")
        val userVersion = readVersion(dbFile)
            ?: return CopyResult(copied = false, reason = "database unreadable")
        if (userVersion >= currentSchemaVersion) {
            return CopyResult(copied = false, reason = "already at schema v$userVersion")
        }

        val stamp = now.format(timestampFmt)
        val targetDir = File(backupRoot, "jiln_attendance_v${userVersion}_$stamp")
        try {
            targetDir.mkdirs()
            copyFile(dbFile, File(targetDir, DB_FILE_NAME))
            listOf("$DB_FILE_NAME-wal", "$DB_FILE_NAME-shm").forEach { suffix ->
                val sidecar = File(dbFile.parentFile, suffix)
                if (sidecar.exists()) copyFile(sidecar, File(targetDir, suffix))
            }
            File(targetDir, "migration-info.txt").writeText(
                "app schema before migration: v$userVersion\n" +
                    "copied at: ${LocalDateTime.now()}\n" +
                    "database: $DB_FILE_NAME\n"
            )
        } catch (e: Exception) {
            runCatching { targetDir.deleteRecursively() }
            throw IllegalStateException(
                "Could not save a safety copy of the old database before migrating. " +
                    "The app was not opened so your data is unchanged. Error: ${e.message}",
                e
            )
        }
        pruneOldCopies(backupRoot, keepCopies)
        return CopyResult(copied = true, directory = targetDir)
    }

    private fun readUserVersion(dbFile: File): Int? = runCatching {
        SQLiteDatabase.openDatabase(
            dbFile.absolutePath, null, SQLiteDatabase.OPEN_READONLY
        ).use { it.version }
    }.getOrNull()

    private fun copyFile(source: File, target: File) {
        FileInputStream(source).use { input ->
            FileOutputStream(target).use { output ->
                input.copyTo(output)
                output.flush()
            }
        }
        // Verify the copy has the same length before trusting it.
        check(target.length() == source.length()) {
            "Safety copy file size mismatch for ${target.name}"
        }
    }

    private fun pruneOldCopies(dir: File, keep: Int) {
        val copies = dir.listFiles()?.filter { it.isDirectory }?.sortedByDescending { it.name }
            ?: return
        copies.drop(keep).forEach { runCatching { it.deleteRecursively() } }
    }
}
