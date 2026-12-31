package ph.jiln.attendance.ui

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File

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

/**
 * Privacy choice before sharing a card. Names stay off unless the user turns
 * them on, and the choice is remembered as the default for next time.
 */
@Composable
fun ShareCardPrivacyDialog(
    initialAllowNames: Boolean,
    onDismiss: () -> Unit,
    onShare: (Boolean) -> Unit
) {
    var allowNames by remember { mutableStateOf(initialAllowNames) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Share card") },
        text = {
            Column {
                Text(
                    "A summary image with the title, period, key numbers and chart, ready for a group chat.",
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
                    Switch(checked = allowNames, onCheckedChange = { allowNames = it })
                }
            }
        },
        confirmButton = { TextButton(onClick = { onShare(allowNames) }) { Text("Share card") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}
