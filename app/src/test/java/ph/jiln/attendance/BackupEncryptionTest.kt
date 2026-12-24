package ph.jiln.attendance

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import ph.jiln.attendance.data.BackupCrypto
import ph.jiln.attendance.data.BackupException
import ph.jiln.attendance.data.BackupJson
import ph.jiln.attendance.data.BackupPayload
import ph.jiln.attendance.data.BackupRetention
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId

/** Optional password encryption for backup files, and the 14-day daily retention rule. */
class BackupEncryptionTest {

    private fun plainBackupJson(): String = BackupJson.build(
        BackupPayload(
            version = 2,
            locations = emptyList(),
            gatheringTypes = emptyList(),
            people = emptyList(),
            qrTokens = emptyList(),
            gatherings = emptyList(),
            attendance = emptyList()
        ),
        settings = null
    )

    @Test
    fun `encrypted backup round trips and keeps a JILNENC1 marker`() {
        val json = plainBackupJson()
        val encrypted = BackupCrypto.encrypt(json, "church-2026")
        assertTrue(BackupCrypto.isEncrypted(encrypted))
        assertTrue(encrypted.startsWith(BackupCrypto.MARKER))
        assertFalse(encrypted.contains("locations"))
        val decrypted = BackupCrypto.decrypt(encrypted, "church-2026")
        assertEquals(json, decrypted)
        // The decrypted text parses exactly like an old backup.
        assertEquals(0, BackupJson.summarize(decrypted).memberCount)
    }

    @Test
    fun `wrong password is refused with a clear message`() {
        val encrypted = BackupCrypto.encrypt(plainBackupJson(), "right-password")
        try {
            BackupCrypto.decrypt(encrypted, "wrong-password")
            fail("expected BackupException")
        } catch (e: BackupException) {
            assertTrue(e.message!!.contains("password", ignoreCase = true))
        }
    }

    @Test
    fun `old plain backups still pass through unchanged`() {
        val json = plainBackupJson()
        assertFalse(BackupCrypto.isEncrypted(json))
        assertEquals(json, BackupCrypto.decrypt(json, "anything"))
    }

    // ---------- retention ----------

    private data class File(val name: String, val lastModified: Long)

    private fun millis(date: String): Long =
        LocalDateTime.parse(date).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()

    private fun backup(dateTime: String): File =
        File("JILN_Backup_${dateTime.replace(" ", "_").replace("-", "-").replace(":", "")}.json", 0L)

    private fun keptNames(files: List<File>, keepLast: Int, now: LocalDate): List<String> {
        val nowMillis = now.atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli() + 12 * 3600_000L
        val keep = BackupRetention.keepIndexes(
            items = files, name = { it.name }, lastModified = { it.lastModified },
            keepLast = keepLast, nowMillis = nowMillis
        )
        return files.filterIndexed { index, _ -> index in keep }.map { it.name }
    }

    @Test
    fun `retention keeps newest N plus newest of each day for 14 days`() {
        val files = listOf(
            backup("2026-12-20 08:00:00"), // today, oldest of today
            backup("2026-12-20 20:00:00"), // today's newest
            backup("2026-12-18 12:00:00"), // newest that day
            backup("2026-12-18 08:00:00"),
            backup("2026-12-10 09:00:00"), // inside 14 days: newest of Dec 10
            backup("2026-12-10 06:00:00"),
            backup("2026-12-06 09:00:00"), // older than 14 days from Dec 20 (Dec 7..Dec 20)
            backup("2026-11-30 09:00:00")
        )
        val kept = keptNames(files, keepLast = 2, now = LocalDate.of(2026, 12, 20))
        assertTrue(kept.contains("JILN_Backup_2026-12-20_200000.json"))
        assertTrue(kept.contains("JILN_Backup_2026-12-18_120000.json")) // newest 2
        assertTrue(kept.contains("JILN_Backup_2026-12-20_080000.json")) // newest of today
        assertTrue(kept.contains("JILN_Backup_2026-12-10_090000.json")) // newest of Dec 10
        assertFalse(kept.contains("JILN_Backup_2026-12-10_060000.json"))
        assertFalse(kept.contains("JILN_Backup_2026-12-18_080000.json"))
        assertFalse(kept.contains("JILN_Backup_2026-12-06_090000.json"))
        assertFalse(kept.contains("JILN_Backup_2026-11-30_090000.json"))
    }

    @Test
    fun `newest backups are always kept even when older than the daily window`() {
        val files = listOf(
            backup("2026-10-01 09:00:00"),
            backup("2026-10-02 09:00:00"),
            backup("2026-10-03 09:00:00")
        )
        val kept = keptNames(files, keepLast = 2, now = LocalDate.of(2026, 12, 20))
        assertEquals(2, kept.size)
        assertTrue(kept.contains("JILN_Backup_2026-10-03_090000.json"))
        assertTrue(kept.contains("JILN_Backup_2026-10-02_090000.json"))
    }
}
