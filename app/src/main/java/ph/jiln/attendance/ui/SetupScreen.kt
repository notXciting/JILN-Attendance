package ph.jiln.attendance.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.R
import ph.jiln.attendance.data.BackupSummary
import ph.jiln.attendance.data.SetupRules

/**
 * First-run setup: this phone serves exactly one location. The user either
 * types its name or loads a backup (which brings its location and all data).
 * Choosing a backup folder stays optional here and can be changed later.
 */
@Composable
fun SetupScreen(
    viewModel: AppViewModel,
    onChooseFolder: () -> Unit
) {
    val settings by viewModel.settings.collectAsState()
    var name by remember { mutableStateOf("") }
    var nameError by remember { mutableStateOf<String?>(null) }
    var backupError by remember { mutableStateOf<String?>(null) }
    var pendingBackupUri by remember { mutableStateOf<android.net.Uri?>(null) }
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

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(JilnColors.Navy)
            .windowInsetsPadding(WindowInsets.safeDrawing)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Image(
            painter = painterResource(R.drawable.logo_header),
            contentDescription = "Jesus Is Lord Church Nabua",
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(16.dp))
                .background(Color.White)
                .padding(16.dp)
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

        // Backup folder (optional, kept from the old onboarding).
        SettingsCard {
            Text(
                "Backup folder",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                settings?.folderName ?: "No folder selected yet",
                style = MaterialTheme.typography.bodyMedium,
                color = if (settings?.folderName == null) MaterialTheme.colorScheme.error
                else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(8.dp))
            Text(
                "Backups and exported sheets are kept in this folder. You can choose or change it later in Settings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = onChooseFolder,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                androidx.compose.material3.Icon(Icons.Filled.Folder, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(
                    if (settings?.hasFolder == true) "Change folder" else "Choose folder",
                    fontWeight = FontWeight.Bold
                )
            }
        }

        SettingsCard {
            Text(
                "Location name",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "This is the church or extension this phone records attendance for.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            OutlinedTextField(
                value = name,
                onValueChange = {
                    name = it
                    nameError = null
                },
                modifier = Modifier.fillMaxWidth(),
                label = { Text("Location name") },
                placeholder = { Text("e.g. Main Church or Topas Sogod") },
                isError = nameError != null,
                supportingText = { nameError?.let { Text(it, color = MaterialTheme.colorScheme.error) } },
                singleLine = true,
                shape = RoundedCornerShape(14.dp)
            )
            Spacer(Modifier.height(10.dp))
            Button(
                onClick = {
                    viewModel.setupWithLocationName(name) { nameError = it }
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Text("Start with this name", fontWeight = FontWeight.Bold)
            }
        }

        SettingsCard {
            Text(
                "Or load a backup",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Restores the backup's location and everything in it: members, gatherings and attendance. A backup with more than one location is refused.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            backupError?.let { error ->
                Text(
                    error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
                Spacer(Modifier.height(8.dp))
            }
            OutlinedButton(
                onClick = { backupLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                shape = RoundedCornerShape(14.dp)
            ) { Text("Load backup file", fontWeight = FontWeight.Bold) }
        }

        Text(
            text = "Works fully offline. The camera is the only permission, used only for QR check-in.",
            style = MaterialTheme.typography.bodySmall,
            color = Color(0xFFB8C4D6),
            textAlign = TextAlign.Center
        )
    }

    if (showBackupConfirm) {
        val summary = pendingSummary
        AlertDialog(
            onDismissRequest = { showBackupConfirm = false },
            title = { Text("Restore this backup?", color = MaterialTheme.colorScheme.primary) },
            text = {
                Column {
                    pendingLocationName?.let { Text("Location: $it", fontWeight = FontWeight.Bold) }
                    if (summary != null) {
                        Spacer(Modifier.height(8.dp))
                        Text("Members: ${summary.memberCount} (${summary.archivedCount} archived)")
                        Text("Attendance records: ${summary.attendanceCount}")
                    }
                    Spacer(Modifier.height(8.dp))
                    Text("This becomes this phone's data. Nothing else on this phone is kept.")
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
                    Text("Restore", fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.primary)
                }
            },
            dismissButton = {
                TextButton(onClick = { showBackupConfirm = false }) { Text("Cancel") }
            }
        )
    }
}
