package ph.jiln.attendance

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import ph.jiln.attendance.data.BackupException
import ph.jiln.attendance.data.SyncImportGuard

/** R4: no sync import without a safety backup when a folder is configured. */
class SyncImportGuardTest {

    @Test
    fun backupRunsBeforeApplying() = runBlocking {
        val order = mutableListOf<String>()
        val result = SyncImportGuard.withSafetyBackup(
            hasFolder = true,
            writeBackup = { order += "backup" },
            apply = { order += "apply"; "imported" }
        )
        assertEquals("imported", result)
        assertEquals(listOf("backup", "apply"), order)
    }

    @Test
    fun failedBackupAbortsBeforeAnyChange() = runBlocking {
        var applied = false
        try {
            SyncImportGuard.withSafetyBackup(
                hasFolder = true,
                writeBackup = { throw IllegalStateException("folder access lost") },
                apply = { applied = true }
            )
            fail("expected BackupException")
        } catch (e: BackupException) {
            assertTrue(e.message!!.contains("folder access lost"))
            assertTrue(e.message!!.contains("Nothing was changed"))
        }
        assertEquals(false, applied)
    }

    @Test
    fun withoutFolderTheUserConfirmationGateSkipsTheBackup() = runBlocking {
        var backedUp = false
        val result = SyncImportGuard.withSafetyBackup(
            hasFolder = false,
            writeBackup = { backedUp = true },
            apply = { "imported" }
        )
        assertEquals("imported", result)
        assertEquals(false, backedUp)
    }
}
