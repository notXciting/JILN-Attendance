package ph.jiln.attendance.ui

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.widget.Toast
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

/**
 * What a share dialog is about to send. Nothing leaves the app until the user
 * taps Share in the preview: every share goes through [SharePreviewDialog].
 */
sealed interface ShareDraft {
    /** Plain text: a Pulse summary or a member attendance report. */
    data class Text(val subject: String, val body: String) : ShareDraft

    /** A rendered PNG card (Pulse or report). */
    data class Image(val file: File) : ShareDraft

    /**
     * A prepared document: PDF report, report packet, ID cards, attendance
     * sheet (DOCX) or backup (JSON). [previewFile] is an optional PDF that
     * stands in for the document in the preview (the sheet's print PDF).
     */
    data class Document(
        val file: File,
        val mime: String,
        val subject: String,
        val note: String = "",
        val previewFile: File? = null
    ) : ShareDraft
}

/** Shares a PNG card from the app cache through the system share sheet. */
fun shareCardImage(context: Context, file: File, chooserTitle: String = "Share card") {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "image/png"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, file.name)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }.onFailure {
        runCatching { Toast.makeText(context, "No app can share this image.", Toast.LENGTH_SHORT).show() }
    }
}

/** Shares plain text through the system share sheet. */
fun shareTextDraft(context: Context, subject: String, body: String, chooserTitle: String = "Share") {
    runCatching {
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        context.startActivity(Intent.createChooser(send, chooserTitle))
    }.onFailure {
        runCatching { Toast.makeText(context, "No app can share this text.", Toast.LENGTH_SHORT).show() }
    }
}

/** Shares a prepared file through the system share sheet. */
fun shareDocumentDraft(
    context: Context,
    file: File,
    mime: String,
    subject: String,
    chooserTitle: String = "Share"
) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, subject)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(intent, chooserTitle))
    }.onFailure {
        runCatching { Toast.makeText(context, "No app can share this file.", Toast.LENGTH_SHORT).show() }
    }
}

/** Sends [draft] through the system share sheet. */
fun shareDraft(context: Context, draft: ShareDraft, chooserTitle: String = "Share") {
    when (draft) {
        is ShareDraft.Text -> shareTextDraft(context, draft.subject, draft.body, chooserTitle)
        is ShareDraft.Image -> shareCardImage(context, draft.file, chooserTitle)
        is ShareDraft.Document -> shareDocumentDraft(context, draft.file, draft.mime, draft.subject, chooserTitle)
    }
}

/**
 * Shows exactly what will be shared before anything is sent: the text for a
 * summary, the first page for a PDF, the file name and size otherwise.
 * Tapping Share opens the phone's share sheet; Close sends nothing.
 */
@Composable
fun SharePreviewDialog(
    draft: ShareDraft,
    onDismiss: () -> Unit,
    title: String = "Share preview",
    chooserTitle: String = "Share"
) {
    val context = LocalContext.current
    var bitmap by remember(draft) { mutableStateOf<Bitmap?>(null) }
    var pageCount by remember(draft) { mutableStateOf<Int?>(null) }
    var loading by remember(draft) { mutableStateOf(true) }

    LaunchedEffect(draft) {
        loading = true
        val (preview, pages) = withContext(Dispatchers.IO) {
            when (draft) {
                is ShareDraft.Text -> Pair<Bitmap?, Int?>(null, null)
                is ShareDraft.Image -> Pair(
                    runCatching { BitmapFactory.decodeFile(draft.file.absolutePath) }.getOrNull(),
                    null
                )
                is ShareDraft.Document -> {
                    val candidate = draft.previewFile ?: draft.file
                    val looksPdf = draft.mime == "application/pdf" ||
                        candidate.name.lowercase(Locale.US).endsWith(".pdf")
                    if (looksPdf) {
                        val rendered = renderPdfFirstPage(candidate)
                        Pair(rendered?.first, rendered?.second)
                    } else {
                        Pair<Bitmap?, Int?>(null, null)
                    }
                }
            }
        }
        bitmap = preview
        pageCount = pages
        loading = false
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column {
                when (draft) {
                    is ShareDraft.Text -> {
                        Text(
                            "This is the exact text that will be shared.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (draft.subject.isNotBlank()) {
                            Spacer(Modifier.height(8.dp))
                            Text(
                                "Subject: ${draft.subject}",
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 320.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f))
                                .verticalScroll(rememberScrollState())
                                .padding(12.dp)
                        ) {
                            Text(
                                draft.body,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    is ShareDraft.Image -> {
                        Text(
                            "This is the image that will be shared, ready for a group chat.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(340.dp),
                            contentAlignment = Alignment.Center
                        ) {
                            when {
                                loading -> CircularProgressIndicator()
                                bitmap != null -> Image(
                                    bitmap = bitmap!!.asImageBitmap(),
                                    contentDescription = "Share preview",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit
                                )
                                else -> Text(
                                    "Could not build the image.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.error
                                )
                            }
                        }
                    }
                    is ShareDraft.Document -> {
                        Text(
                            draft.note.ifBlank { "Check the file before sending it." },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        if (loading) {
                            Box(
                                modifier = Modifier.fillMaxWidth().height(200.dp),
                                contentAlignment = Alignment.Center
                            ) { CircularProgressIndicator() }
                        } else if (bitmap != null) {
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(340.dp),
                                contentAlignment = Alignment.Center
                            ) {
                                Image(
                                    bitmap = bitmap!!.asImageBitmap(),
                                    contentDescription = "File preview",
                                    modifier = Modifier.fillMaxSize(),
                                    contentScale = ContentScale.Fit
                                )
                            }
                        }
                        Spacer(Modifier.height(10.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(
                                    draft.file.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    buildString {
                                        append(fileTypeLabel(draft))
                                        append(" · ")
                                        append(formatFileSize(draft.file.length()))
                                        val pages = pageCount
                                        if (pages != null && pages > 1) {
                                            append(" · $pages pages")
                                            append(if (pages > 1) " (page 1 shown)" else "")
                                        }
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !loading,
                onClick = {
                    shareDraft(context, draft, chooserTitle)
                    onDismiss()
                }
            ) { Text("Share", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

/**
 * Shows what the share card will look like before anything is sent, with the
 * names switch. The card is rebuilt whenever the switch changes; names stay
 * off unless the user turns them on, and the choice is remembered as the
 * default for next time.
 */
@Composable
fun ShareCardPreviewDialog(
    initialAllowNames: Boolean,
    buildCard: (Boolean, (File?, String?) -> Unit) -> Unit,
    onAllowNamesChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    chooserTitle: String = "Share card"
) {
    val context = LocalContext.current
    var allowNames by remember { mutableStateOf(initialAllowNames) }
    var file by remember { mutableStateOf<File?>(null) }
    var stamp by remember { mutableStateOf(0L) }
    var error by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(true) }

    LaunchedEffect(allowNames) {
        loading = true
        error = null
        buildCard(allowNames) { built, buildError ->
            loading = false
            file = built
            stamp = built?.let { it.lastModified() + it.length() } ?: 0L
            error = buildError
        }
    }

    val bitmap = remember(stamp, allowNames, file?.absolutePath) {
        file?.let { f -> runCatching { BitmapFactory.decodeFile(f.absolutePath) }.getOrNull() }
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share card preview") },
        text = {
            Column {
                Text(
                    "This is the image that will be shared, ready for a group chat.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(12.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("Include member names", style = MaterialTheme.typography.bodyLarge)
                        Text(
                            if (allowNames) "On — the card may list a few names."
                            else "Off — totals only: no names, phones or birthdates.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = allowNames,
                        onCheckedChange = {
                            allowNames = it
                            onAllowNamesChange(it)
                        }
                    )
                }
                Spacer(Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(340.dp),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        loading -> CircularProgressIndicator()
                        bitmap != null -> Image(
                            bitmap = bitmap.asImageBitmap(),
                            contentDescription = "Share card preview",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                        else -> Text(
                            error ?: "Could not build the card.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = file != null && !loading,
                onClick = {
                    file?.let { shareCardImage(context, it, chooserTitle) }
                    onDismiss()
                }
            ) { Text("Share", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Close") } }
    )
}

private fun fileTypeLabel(draft: ShareDraft.Document): String = when {
    draft.mime == "application/pdf" -> "PDF"
    draft.mime == "application/json" -> "Backup file"
    draft.mime.startsWith("application/vnd.openxmlformats") -> "Word document"
    else -> draft.mime.substringAfter('/').uppercase(Locale.US).ifBlank { "File" }
}

private fun formatFileSize(bytes: Long): String = when {
    bytes >= 1024 * 1024 -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
    bytes >= 1024 -> String.format(Locale.US, "%.0f KB", bytes / 1024.0)
    else -> "$bytes B"
}

/** Renders page 1 of [file] with the platform PDF renderer; null when unreadable. */
private fun renderPdfFirstPage(file: File): Pair<Bitmap, Int>? {
    var fd: ParcelFileDescriptor? = null
    var renderer: PdfRenderer? = null
    return try {
        fd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        renderer = PdfRenderer(fd)
        val count = renderer.pageCount
        if (count <= 0) {
            null
        } else {
            val page = renderer.openPage(0)
            try {
                val scale = 1.6f
                val width = (page.width * scale).toInt().coerceAtLeast(1)
                val height = (page.height * scale).toInt().coerceAtLeast(1)
                val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
                bitmap.eraseColor(android.graphics.Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                bitmap to count
            } finally {
                runCatching { page.close() }
            }
        }
    } catch (t: Throwable) {
        null
    } finally {
        runCatching { renderer?.close() }
        runCatching { fd?.close() }
    }
}
