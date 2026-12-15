package ph.jiln.attendance.data

import java.time.Instant
import java.time.ZoneId

/** How often auto-backup runs. Persisted by [name] in DataStore. */
enum class BackupFrequency(val label: String) {
    EVERY_CHANGE("Every change"),
    DAILY("Daily"),
    WEEKLY("Weekly");

    companion object {
        fun fromName(name: String?): BackupFrequency =
            entries.firstOrNull { it.name == name } ?: EVERY_CHANGE
    }
}

object BackupSchedule {

    const val WEEK_MILLIS: Long = 7L * 24 * 60 * 60 * 1000

    /**
     * Whether an automatic backup is due.
     *
     * - Every change: only when [hasChanges] is true (debounced after edits
     *   and flushed when leaving the app).
     * - Daily: once per calendar day — due when there has never been a
     *   backup, or the last one was on an earlier local date. Checked when
     *   the app opens or is left, so it needs no background service.
     * - Weekly: due when never backed up, or at least 7 days have passed.
     */
    fun shouldBackup(
        frequency: BackupFrequency,
        lastBackupAtMillis: Long,
        nowMillis: Long,
        hasChanges: Boolean
    ): Boolean = when (frequency) {
        BackupFrequency.EVERY_CHANGE -> hasChanges
        BackupFrequency.DAILY -> lastBackupAtMillis <= 0L || !sameLocalDate(lastBackupAtMillis, nowMillis)
        BackupFrequency.WEEKLY -> lastBackupAtMillis <= 0L || nowMillis - lastBackupAtMillis >= WEEK_MILLIS
    }

    private fun sameLocalDate(aMillis: Long, bMillis: Long): Boolean {
        val zone = ZoneId.systemDefault()
        val a = Instant.ofEpochMilli(aMillis).atZone(zone).toLocalDate()
        val b = Instant.ofEpochMilli(bMillis).atZone(zone).toLocalDate()
        return a == b
    }
}
