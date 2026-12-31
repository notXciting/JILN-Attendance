package ph.jiln.attendance.data

import java.io.ByteArrayOutputStream
import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

/**
 * Facts included in the redacted diagnostics export. Only counts, versions
 * and device facts — never member names, phone numbers, notes or tokens.
 */
data class DiagnosticInfo(
    val appVersion: String,
    val versionCode: Int,
    val deviceModel: String,
    val androidSdk: Int,
    val androidRelease: String,
    val locationCount: Int,
    val memberCount: Int,
    val activeMemberCount: Int,
    val archivedMemberCount: Int,
    val gatheringCount: Int,
    val attendanceRecordCount: Int,
    val hasBackupFolder: Boolean,
    val backupFolderName: String? = null,
    val lastBackupFileName: String? = null,
    val lastBackupAt: Long = 0L,
    val appLockEnabled: Boolean = false,
    val recentErrors: List<String> = emptyList()
)

/**
 * Builds the redacted diagnostics ZIP the user shares by hand (5.5). No
 * network: the file only leaves the phone through the system share sheet.
 */
object Diagnostics {

    private val stamp = DateTimeFormatter.ofPattern("yyyyMMdd-HHmm").withZone(ZoneId.systemDefault())

    fun fileName(nowMillis: Long): String =
        "jiln-diagnostics-" + stamp.format(Instant.ofEpochMilli(nowMillis)) + ".zip"

    /**
     * Removes phone numbers, emails, long digit runs and capitalized words
     * (member names) from free text, so an error line can never leak a person.
     */
    fun redact(line: String): String {
        var out = line.replace(Regex("[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}"), "[email]")
        out = out.replace(Regex("\\+?\\d[\\d\\s-]{6,}\\d"), "[number]")
        out = out.replace(Regex("\\b\\d{3,}\\b"), "[digits]")
        // Any capitalized word after the first one is treated as a possible
        // person or place name and masked.
        out = out.replace(Regex("(?<= )\\b[\\p{Lu}][\\p{L}'’-]+\\b"), "[name]")
        return out.take(240)
    }

    fun reportText(info: DiagnosticInfo, nowMillis: Long): String = buildString {
        appendLine("JILN Attendance diagnostics")
        appendLine("Generated: " + stamp.format(Instant.ofEpochMilli(nowMillis)))
        appendLine("App version: ${info.appVersion} (${info.versionCode})")
        appendLine("Device: ${info.deviceModel}")
        appendLine("Android: ${info.androidRelease} (SDK ${info.androidSdk})")
        appendLine()
        appendLine("Data counts")
        appendLine("  Locations: ${info.locationCount}")
        appendLine("  Members: ${info.memberCount} (active ${info.activeMemberCount}, archived ${info.archivedMemberCount})")
        appendLine("  Gatherings: ${info.gatheringCount}")
        appendLine("  Attendance records: ${info.attendanceRecordCount}")
        appendLine()
        appendLine("Backup")
        appendLine("  Backup folder set: ${if (info.hasBackupFolder) "yes" else "no"}")
        appendLine("  Last backup time: " + if (info.lastBackupAt > 0L)
            Instant.ofEpochMilli(info.lastBackupAt).atZone(ZoneId.systemDefault())
                .toLocalDateTime().toString() else "never")
        appendLine("  Last backup file: ${info.lastBackupFileName?.let { redact(it) } ?: "none"}")
        appendLine("  App lock enabled: ${if (info.appLockEnabled) "yes" else "no"}")
        appendLine()
        appendLine("Recent errors (${info.recentErrors.size})")
        if (info.recentErrors.isEmpty()) appendLine("  none")
        else for (line in info.recentErrors) appendLine("  - " + redact(line))
        appendLine()
        appendLine("No member names, phone numbers, notes or QR tokens are included.")
    }

    fun zipBytes(info: DiagnosticInfo, nowMillis: Long): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("report.txt"))
            zip.write(reportText(info, nowMillis).toByteArray(Charsets.UTF_8))
            zip.closeEntry()
            zip.putNextEntry(ZipEntry("README.txt"))
            zip.write(
                ("This ZIP was made by JILN Attendance on this phone. It contains only app " +
                    "version, device model, record counts and a redacted error list. " +
                    "Share it yourself; the app never uploads anything.\n").toByteArray(Charsets.UTF_8)
            )
            zip.closeEntry()
        }
        return out.toByteArray()
    }
}

/** In-memory ring of the last local errors, so diagnostics can include them. */
object LocalErrorLog {
    private const val MAX = 20
    private val lines = ArrayDeque<String>()

    fun record(message: String?, atMillis: Long = System.currentTimeMillis()) {
        val text = (message ?: "Unknown error").lineSequence().firstOrNull().orEmpty().trim()
        if (text.isEmpty()) return
        synchronized(lines) {
            lines.addFirst("$atMillis $text")
            while (lines.size > MAX) lines.removeLast()
        }
    }

    fun recent(): List<String> = synchronized(lines) { lines.toList() }
}
