package ph.jiln.attendance.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.R
import ph.jiln.attendance.data.BackupSummary
import ph.jiln.attendance.data.SetupRules

@Composable
fun SetupScreen(
    viewModel: AppViewModel,
    onChooseFolder: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    var name by remember { mutableStateOf("") }
    var nameError by remember { mutableStateOf<String?>(null) }
    var backupError by remember { mutableStateOf<String?>(null) }
    var pendingBackupUri by remember { mutableStateOf<Uri?>(null) }
    var pendingSummary by remember { mutableStateOf<BackupSummary?>(null) }
    var pendingLocationName by remember { mutableStateOf<String?>(null) }
    var showBackupConfirm by remember { mutableStateOf(false) }

    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        backupError = null
        viewModel.inspectBackup(uri) { summary, names, error ->
            when {
                error != null -> backupError = error
                summary == null || names == null -> backupError = "Could not read this backup."
                else -> {
                    val locationError = SetupRules.backupLocationError(names)
                    if (locationError != null) {
                        backupError = locationError
                    } else {
                        pendingBackupUri = uri
                        pendingSummary = summary
                        pendingLocationName = names.firstOrNull()
                        showBackupConfirm = true
                    }
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(JilnColors.Navy)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .imePadding()
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // The logo stays reachable to tests/Screen readers by its content
            // description, and is capped so the first card is visible without scrolling.
            Image(
                painter = painterResource(R.drawable.logo_header),
                contentDescription = "Jesus Is Lord Church Nabua",
                modifier = Modifier
                    .fillMaxWidth()
                    .height(84.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(Color.White)
                    .padding(12.dp),
                contentScale = ContentScale.Fit
            )
            Text(
                text = "Set up this phone",
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                textAlign = TextAlign.Center
            )
            Text(
                text = "Each phone serves one location. Type its name, or load a backup to bring back its location and all of its members and attendance.",
                style = MaterialTheme.typography.bodyLarge,
                color = Color(0xFFD3DEEF),
                textAlign = TextAlign.Center
            )

            // 1. Primary: name this phone's location.
            JilnCard {
                Text(
                    "Location name",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer4()
                Text(
                    "The church or extension this phone records attendance for.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                JilnTextField(
                    value = name,
                    onValueChange = {
                        name = it
                        nameError = null
                    },
                    label = "Location name",
                    placeholder = "e.g. Main Church or Topas Sogod",
                    isError = nameError != null,
                    supportingText = nameError?.let { { Text(it, color = MaterialTheme.colorScheme.error) } }
                )
                Spacer(Modifier.height(12.dp))
                JilnPrimaryButton(
                    text = "Start with this name",
                    icon = Icons.Filled.Check,
                    onClick = { viewModel.setupWithLocationName(name) { nameError = it } },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 2. Secondary: bring back an existing location from a backup.
            JilnCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(
                        icon = Icons.Filled.Restore,
                        container = MaterialTheme.colorScheme.surfaceVariant,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Or load a backup",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Restores the backup's location and everything in it. A backup with more than one location is refused.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                backupError?.let { error ->
                    Spacer(Modifier.height(10.dp))
                    StatusBanner(tone = BannerTone.ERROR, title = "Could not use this backup", message = error)
                }
                Spacer(Modifier.height(12.dp))
                JilnSecondaryButton(
                    text = "Load backup file",
                    icon = Icons.Filled.Restore,
                    onClick = { backupLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 3. Optional and neutral: nothing is "wrong" before it is chosen.
            JilnCard(tonal = true) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(
                        icon = Icons.Filled.Folder,
                        size = 40.dp,
                        container = MaterialTheme.colorScheme.surface,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Backup folder · optional",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            settings?.folderName ?: "You can choose this now or later in Settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    "Backups and exported sheets are kept in this folder.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                JilnSecondaryButton(
                    text = if (settings?.hasFolder == true) "Change folder" else "Choose folder",
                    icon = Icons.Filled.Folder,
                    onClick = onChooseFolder,
                    modifier = Modifier.fillMaxWidth()
                )
            }

            Text(
                text = "Works fully offline. The camera is the only permission, used only for QR check-in.",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFB8C4D6),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
    }

    if (showBackupConfirm) {
        val summary = pendingSummary
        AlertDialog(
            onDismissRequest = { showBackupConfirm = false },
            title = { Text("Restore this backup?", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Column {
                    pendingLocationName?.let { Text("Location: $it", style = MaterialTheme.typography.titleSmall) }
                    if (summary != null) {
                        Spacer(Modifier.height(8.dp))
                        Text("Members: ${summary.memberCount} (${summary.archivedCount} archived)")
                        Text("Attendance records: ${summary.attendanceCount}")
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("This becomes this phone's data. Nothing else on this phone is kept.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val uri = pendingBackupUri
                    showBackupConfirm = false
                    if (uri != null) {
                        viewModel.setupFromBackup(uri) { backupError = it }
                    }
                }) {
                    Text("Restore", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBackupConfirm = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun Spacer4() {
    androidx.compose.foundation.layout.Spacer(Modifier.height(4.dp))
}
