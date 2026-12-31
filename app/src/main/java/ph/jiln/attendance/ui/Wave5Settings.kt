package ph.jiln.attendance.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.data.AppSettings

/**
 * Sample data card (5.5): add or remove the tagged demo members. Everything
 * the demo creates carries the DEMO tag, so removing it never touches real
 * records.
 */
@Composable
fun SampleDataCard(
    viewModel: AppViewModel,
    settings: AppSettings
) {
    Text(
        if (settings.demoActive)
            "Sample data is on. Every sample member is tagged DEMO and can be removed in one tap."
        else "Try the app with a few sample people. Everything is tagged DEMO so it is easy to remove.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurface
    )
    Spacer(Modifier.height(10.dp))
    if (settings.demoActive) {
        JilnSecondaryButton(
            text = "Remove sample data",
            onClick = { viewModel.clearDemoData() },
            modifier = Modifier.fillMaxWidth()
        )
    } else {
        JilnSecondaryButton(
            text = "Add sample data",
            onClick = { viewModel.startDemoData() },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Language card (Q3 groundwork: English only in 5.x). */
@Composable
fun LanguageSettingsCard(
    viewModel: AppViewModel,
    settings: AppSettings
) {
    val current = ph.jiln.attendance.data.AppLanguage.fromTag(settings.languageTag)
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(
            "Language: ${current.label}",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
        Text(
            "English only for now. The app is ready for translations later — exported files, backups and member names stay as they are.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        for (language in ph.jiln.attendance.data.AppLanguage.entries) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(
                        language.label,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    if (!language.isAvailable) {
                        Text(
                            "Coming later",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Switch(
                    checked = current == language,
                    enabled = language.isAvailable,
                    onCheckedChange = { if (it) viewModel.setLanguage(language) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
        }
    }
}

/** "What's new" sheet shown once after an update. */
@Composable
fun WhatsNewDialog(
    versionCode: Int,
    onDismiss: () -> Unit
) {
    val notes = ph.jiln.attendance.data.WhatsNew.forVersion(versionCode)
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                "What's new",
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (line in notes) {
                    Row(verticalAlignment = Alignment.Top) {
                        Text(
                            "•",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(end = 8.dp)
                        )
                        Text(
                            line,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        },
        confirmButton = {
            androidx.compose.material3.TextButton(onClick = onDismiss) {
                Text("Got it", style = MaterialTheme.typography.labelLarge)
            }
        }
    )
}
