package ph.jiln.attendance.data

/**
 * R4: a sync import must not change data until a safety backup has been
 * written (when a backup folder is set). If the backup fails, the import is
 * aborted with the reason and nothing changes. Without a folder the UI warns
 * and asks the user before continuing.
 *
 * Pure policy object so the ordering/abort behavior is unit-tested without
 * Android.
 */
object SyncImportGuard {

    suspend fun <T> withSafetyBackup(
        hasFolder: Boolean,
        writeBackup: suspend () -> Unit,
        apply: suspend () -> T
    ): T {
        if (hasFolder) {
            try {
                writeBackup()
            } catch (e: Exception) {
                throw BackupException(
                    "Could not write a safety backup before importing: " +
                        "${e.message ?: "unknown error"}. Nothing was changed."
                )
            }
        }
        return apply()
    }
}
