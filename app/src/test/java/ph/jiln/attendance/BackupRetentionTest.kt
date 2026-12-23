package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Test
import ph.jiln.attendance.data.BackupRetention

/** R5: retention must never delete the newest backup just because a provider reports mtime 0. */
class BackupRetentionTest {

    private data class File(val name: String, val lastModified: Long)

    private fun newestFirst(files: List<File>): List<String> =
        BackupRetention.newestFirst(files, { it.name }, { it.lastModified }).map { it.name }

    private fun backup(day: Int, lastModified: Long = 0L) =
        File("JILN_Backup_2026-12-%02d_100000.json".format(day), lastModified)

    @Test
    fun modificationTimeOrdersNewestFirst() {
        val files = listOf(
            backup(day = 1, lastModified = 100L),
            backup(day = 3, lastModified = 300L),
            backup(day = 2, lastModified = 200L)
        )
        assertEquals(
            listOf(
                "JILN_Backup_2026-12-03_100000.json",
                "JILN_Backup_2026-12-02_100000.json",
                "JILN_Backup_2026-12-01_100000.json"
            ),
            newestFirst(files)
        )
    }

    @Test
    fun unknownModificationTimeFallsBackToTheNameTimestamp() {
        // Every mtime is 0: the timestamped names still order chronologically,
        // so pruning keeps Dec 3 and deletes Dec 1 first.
        val files = listOf(backup(1), backup(3), backup(2))
        assertEquals(
            listOf(
                "JILN_Backup_2026-12-03_100000.json",
                "JILN_Backup_2026-12-02_100000.json",
                "JILN_Backup_2026-12-01_100000.json"
            ),
            newestFirst(files)
        )
    }

    @Test
    fun aZeroTimestampDoesNotSinkANewerBackupBelowAnOlderOne() {
        // Dec 2 has a real (old) mtime; Dec 3's provider reports 0.
        val files = listOf(
            backup(day = 2, lastModified = 1_000L),
            backup(day = 3, lastModified = 0L)
        )
        assertEquals(
            listOf(
                "JILN_Backup_2026-12-03_100000.json",
                "JILN_Backup_2026-12-02_100000.json"
            ),
            newestFirst(files)
        )
    }

    @Test
    fun unparseableNamesSortLast() {
        val files = listOf(
            File("random.json", 0L),
            backup(day = 5)
        )
        assertEquals(
            listOf("JILN_Backup_2026-12-05_100000.json", "random.json"),
            newestFirst(files)
        )
        assertEquals(0L, BackupRetention.stampFromName("random.json"))
        assertEquals(0L, BackupRetention.stampFromName("JILN_Backup_not-a-date.json"))
    }

    @Test
    fun pruneDropsOnlyTheOldestBeyondTheKeepCount() {
        val files = (1..6).map { backup(it) }
        val kept = newestFirst(files).take(3)
        assertEquals(
            listOf(
                "JILN_Backup_2026-12-06_100000.json",
                "JILN_Backup_2026-12-05_100000.json",
                "JILN_Backup_2026-12-04_100000.json"
            ),
            kept
        )
    }
}
