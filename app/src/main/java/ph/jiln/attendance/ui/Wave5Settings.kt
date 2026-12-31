package ph.jiln.attendance.ui

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Notifications
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import ph.jiln.attendance.data.AppSettings
import ph.jiln.attendance.data.NotificationPlanner

/**
 * Settings card for the opt-in, on-device reminders (Q1). Every switch is off
 * by default; turning the first one on asks Android for notification
 * permission. Nothing leaves the phone — the app has no internet permission.
 */
@Composable
fun RemindersSettingsCard(
    viewModel: AppViewModel,
    settings: AppSettings
) {
    val context = LocalContext.current
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { }

    fun askPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= 33) {
            val granted = ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                runCatching { permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) }
            }
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            "Off by default. Reminders are made on this phone only — no server, no accounts, no internet.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ReminderSwitchRow(
            title = "Remind me on my weekly service day",
            subtitle = "Every week, at the time below",
            checked = settings.notifyServiceReminder,
            onChange = {
                if (it) askPermissionIfNeeded()
                viewModel.setNotifyServiceReminder(it)
            }
        )
        ReminderSwitchRow(
            title = "Birthday reminders",
            subtitle = "Birthdays of active members, at the time below",
            checked = settings.notifyBirthdays,
            onChange = {
                if (it) askPermissionIfNeeded()
                viewModel.setNotifyBirthdays(it)
            }
        )
        ReminderSwitchRow(
            title = "Remind me when a backup is overdue",
            subtitle = "After ${NotificationPlanner.BACKUP_OVERDUE_DAYS} days without a backup",
            checked = settings.notifyBackupOverdue,
            onChange = {
                if (it) askPermissionIfNeeded()
                viewModel.setNotifyBackupOverdue(it)
            }
        )
        ReminderSwitchRow(
            title = "Weekly packet reminder",
            subtitle = "Every Monday",
            checked = settings.notifyPacketReminder,
            onChange = {
                if (it) askPermissionIfNeeded()
                viewModel.setNotifyPacketReminder(it)
            }
        )
        Text(
            "Reminder time: ${NotificationPlanner.timeLabel(settings.notifyTimeMinutes)}",
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            for (minutes in listOf(6 * 60, 8 * 60, 18 * 60, 20 * 60)) {
                androidx.compose.material3.OutlinedButton(
                    onClick = { viewModel.setNotifyTimeMinutes(minutes) },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(
                        JilnTokens.PillPercent
                    ),
                    enabled = settings.notifyTimeMinutes != minutes
                ) {
                    Text(NotificationPlanner.timeLabel(minutes))
                }
            }
        }
        Spacer(Modifier.height(4.dp))
        JilnSecondaryButton(
            text = "Send a test reminder",
            icon = Icons.Filled.Notifications,
            onClick = { askPermissionIfNeeded(); viewModel.sendTestReminder() },
            modifier = Modifier.fillMaxWidth()
        )
    }
}

@Composable
private fun ReminderSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onChange: (Boolean) -> Unit
) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Switch(
            checked = checked,
            onCheckedChange = onChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary
            )
        )
    }
}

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

/** Row used by the About card: small icon + title, tappable. */
@Composable
fun ScheduleHint() {
    Row(verticalAlignment = Alignment.CenterVertically) {
        androidx.compose.material3.Icon(
            Icons.Filled.Schedule,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(2.dp))
    }
}
