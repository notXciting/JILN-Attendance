package ph.jiln.attendance.data

import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/**
 * Ordering for backup retention.
 *
 * Some SAF providers report `lastModified = 0`. Sorting by that used to make
 * pruning delete arbitrary backups instead of the oldest ones, so when the
 * timestamp is unknown the date encoded in the backup file name is used.
 *
 * Generic over the item type so it stays JVM-testable (the app passes
 * [BackupFileInfo], which holds an Android Uri).
 */
object BackupRetention {

    private const val PREFIX = "JILN_Backup_"
    private const val SUFFIX = ".json"
    private val NAME_FORMAT: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd_HHmmss")

    /** Newest first, by modification time or (when unknown) by name timestamp. */
    fun <T> newestFirst(
        items: List<T>,
        name: (T) -> String,
        lastModified: (T) -> Long
    ): List<T> = items.sortedWith(
        compareByDescending<T> { sortStamp(name(it), lastModified(it)) }
            .thenByDescending { name(it) }
    )

    /** Modification time, or the date encoded in the backup name when it is unknown (0). */
    fun sortStamp(name: String, lastModified: Long): Long =
        lastModified.takeIf { it > 0L } ?: stampFromName(name)

    internal fun stampFromName(name: String): Long {
        if (!name.startsWith(PREFIX) || !name.endsWith(SUFFIX)) return 0L
        val raw = name.removePrefix(PREFIX).removeSuffix(SUFFIX)
        return runCatching {
            LocalDateTime.parse(raw, NAME_FORMAT)
                .atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        }.getOrDefault(0L)
    }
}
