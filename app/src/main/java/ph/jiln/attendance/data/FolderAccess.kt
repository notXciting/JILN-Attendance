package ph.jiln.attendance.data

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import java.io.FileNotFoundException

data class BackupFileInfo(
    val name: String,
    val uri: Uri,
    val lastModified: Long,
    val size: Long
)

/** Whether the saved backup/export folder can still be used. */
enum class FolderAccessState { NO_FOLDER, OK, LOST }

/**
 * Helpers for the user-selected SAF folder. All file IO goes through the
 * persisted tree URI, so no storage permission is ever requested.
 */
object FolderAccess {

    fun tree(context: Context, uriString: String?): DocumentFile? {
        if (uriString.isNullOrBlank()) return null
        return runCatching {
            DocumentFile.fromTreeUri(context, Uri.parse(uriString))
        }.getOrNull()?.takeIf { it.canWrite() }
    }

    fun treeFromUri(context: Context, uri: Uri): DocumentFile? =
        runCatching { DocumentFile.fromTreeUri(context, uri) }.getOrNull()

    /**
     * Finds the named subfolder inside [parent], creating it if needed.
     * Returns the parent itself if the subfolder cannot be created, so
     * callers can always write somewhere sensible.
     */
    fun childDirectory(context: Context, parent: DocumentFile, name: String): DocumentFile {
        val existing = runCatching { parent.findFile(name) }.getOrNull()
        if (existing != null && existing.isDirectory) return existing
        val created = runCatching { parent.createDirectory(name) }.getOrNull()
        return created ?: parent
    }

    fun displayName(context: Context, uriString: String?): String? {
        if (uriString.isNullOrBlank()) return null
        val uri = Uri.parse(uriString)
        // Tree URIs look like .../tree/primary%3ADocuments%2FJILN
        val decoded = Uri.decode(uri.toString())
        val segment = decoded.substringAfterLast('/').substringAfterLast(':')
        return segment.ifBlank { null }
    }

    /**
     * Creates (or truncates) a file in the tree. If a file with the same name
     * already exists it is overwritten, keeping names deterministic.
     */
    fun createOrReplaceFile(
        context: Context,
        tree: DocumentFile,
        mimeType: String,
        name: String
    ): Uri {
        tree.findFile(name)?.let { existing ->
            if (existing.canWrite()) {
                context.contentResolver.openOutputStream(existing.uri, "wt")?.use { out ->
                    // Truncate only; caller writes content next.
                }
                return existing.uri
            }
        }
        val created = tree.createFile(mimeType, name)
            ?: throw IllegalStateException("Could not create file '$name' in the selected folder.")
        return created.uri
    }

    fun writeBytes(context: Context, uri: Uri, bytes: ByteArray) {
        context.contentResolver.openOutputStream(uri, "wt")?.use { out ->
            out.write(bytes)
        } ?: throw FileNotFoundException("Could not open '$uri' for writing.")
    }

    fun writeText(context: Context, uri: Uri, text: String) =
        writeBytes(context, uri, text.toByteArray(Charsets.UTF_8))

    fun readText(context: Context, uri: Uri): String {
        context.contentResolver.openInputStream(uri)?.use { input ->
            return input.readBytes().toString(Charsets.UTF_8)
        } ?: throw FileNotFoundException("Could not open '$uri' for reading.")
    }

    fun listBackups(context: Context, tree: DocumentFile): List<BackupFileInfo> {
        return tree.listFiles()
            .filter { file ->
                file.isFile && file.name?.startsWith("JILN_Backup_") == true &&
                    file.name?.endsWith(".json") == true
            }
            .map { file ->
                BackupFileInfo(
                    name = file.name.orEmpty(),
                    uri = file.uri,
                    lastModified = file.lastModified(),
                    size = file.length()
                )
            }
            .let { files ->
                BackupRetention.newestFirst(files, { it.name }, { it.lastModified })
            }
    }

    /**
     * Retention: keeps the newest [keep] backups plus the newest backup of
     * each day for the last 14 days. Files named in [protectNames] (the backup
     * just written, or the file being restored) are never deleted.
     */
    fun pruneOldBackups(
        context: Context,
        tree: DocumentFile,
        keep: Int = 5,
        protectNames: Set<String> = emptySet(),
        nowMillis: Long = System.currentTimeMillis()
    ) {
        val backups = listBackups(context, tree)
        val keepIndexes = BackupRetention.keepIndexes(
            items = backups,
            name = { it.name },
            lastModified = { it.lastModified },
            keepLast = keep,
            nowMillis = nowMillis
        )
        backups.forEachIndexed { index, info ->
            if (index !in keepIndexes && info.name !in protectNames) {
                runCatching {
                    DocumentFile.fromSingleUri(context, info.uri)?.delete()
                }
            }
        }
    }
}
