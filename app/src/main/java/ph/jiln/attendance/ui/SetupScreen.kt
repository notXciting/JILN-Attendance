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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Info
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
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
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
    var pendingPassword by remember { mutableStateOf<String?>(null) }
    var showBackupConfirm by remember { mutableStateOf(false) }

    var showPasswordPrompt by remember { mutableStateOf(false) }
    var promptUri by remember { mutableStateOf<Uri?>(null) }
    var promptPassword by remember { mutableStateOf("") }
    var promptError by remember { mutableStateOf<String?>(null) }
    val scope = rememberCoroutineScope()

    fun handleInspected(
        uri: Uri,
        password: String?,
        summary: BackupSummary?,
        names: List<String>?,
        error: String?
    ): String? {
        if (error != null) return error
        if (summary == null || names == null) return "Could not read this backup."
        val locationError = SetupRules.backupLocationError(names)
        if (locationError != null) return locationError
        pendingBackupUri = uri
        pendingSummary = summary
        pendingLocationName = names.firstOrNull()
        pendingPassword = password
        showBackupConfirm = true
        return null
    }

    val backupLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        backupError = null
        // Password-protected files ask for the password first; nothing is
        // read or changed until the password opens the file.
        scope.launch {
            val encrypted = runCatching { viewModel.backupIsEncrypted(uri) }.getOrDefault(false)
            if (encrypted) {
                promptUri = uri
                promptPassword = ""
                promptError = null
                showPasswordPrompt = true
            } else {
                viewModel.inspectBackup(uri, null) { summary, names, error ->
                    backupError = handleInspected(uri, null, summary, names, error)
                }
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(JilnColors.Navy)
            .windowInsetsPadding(WindowInsets.safeDrawing)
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
                text = "Each phone records one location. Enter its name or load a backup.",
                style = MaterialTheme.typography.bodyLarge,
                color = Color(0xFFD3DEEF),
                textAlign = TextAlign.Center
            )

            // 1. Backup folder (recommended, skippable). Choosing a folder
            // turns auto-backup on.
            JilnCard(tonal = true) {
                val folderName = settings?.folderName
                val hasFolder = settings?.hasFolder == true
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
                            "Backup folder · Recommended",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            if (hasFolder) folderName.orEmpty() else "You can choose this now or later in Settings.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (hasFolder) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (hasFolder) {
                        TextButton(onClick = onChooseFolder) {
                            Text("Change", style = MaterialTheme.typography.labelLarge)
                        }
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    if (hasFolder) {
                        "Backups and exported sheets are kept in this folder. Auto-backup is on."
                    } else {
                        "Backups and exported sheets are kept in this folder. Auto-backup turns on once you choose a folder."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (!hasFolder) {
                    Spacer(Modifier.height(10.dp))
                    JilnSecondaryButton(
                        text = "Choose folder",
                        icon = Icons.Filled.Folder,
                        onClick = onChooseFolder,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // 2. Name this phone's location.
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
                    placeholder = "e.g. Main Church",
                    isError = nameError != null,
                    supportingText = nameError?.let { { Text(it, color = MaterialTheme.colorScheme.error) } }
                )
                Spacer(Modifier.height(12.dp))
                JilnPrimaryButton(
                    text = "Start with this name",
                    icon = Icons.Filled.Check,
                    enabled = SetupRules.canStartWithName(name),
                    onClick = {
                        viewModel.setupWithLocationName(SetupRules.normalizeLocationName(name)) { nameError = it }
                    },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // Optional: look around first with clearly tagged DEMO sample data.
            JilnCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(
                        icon = Icons.Filled.Info,
                        container = MaterialTheme.colorScheme.surfaceVariant,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Just exploring?",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Add sample members and services, clearly marked DEMO. Remove them in one tap later — real records are never mixed in.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                Spacer(Modifier.height(12.dp))
                JilnSecondaryButton(
                    text = "Explore with sample data",
                    icon = Icons.Filled.Info,
                    onClick = { viewModel.startDemoOnboarding() },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            // 3. Bring back an existing location from a backup.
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
                            "Restores the backup's location and all of its members and attendance.",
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

            Text(
                text = "Works fully offline. The camera is the only permission, used only for QR check-in.",
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFFB8C4D6),
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(bottom = 8.dp)
            )
        }
    }

    if (showPasswordPrompt) {
        AlertDialog(
            onDismissRequest = { showPasswordPrompt = false },
            title = {
                Text(
                    "Password-protected backup",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column {
                    Text(
                        "Enter the password used to create this backup.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    JilnTextField(
                        value = promptPassword,
                        onValueChange = { promptPassword = it; promptError = null },
                        label = "Backup password",
                        isError = promptError != null,
                        supportingText = promptError?.let { { Text(it, color = MaterialTheme.colorScheme.error) } },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation()
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val uri = promptUri ?: return@TextButton
                    val password = promptPassword
                    viewModel.inspectBackup(uri, password) { summary, names, error ->
                        val problem = handleInspected(uri, password, summary, names, error)
                        if (problem != null) {
                            promptError = problem
                        } else {
                            showPasswordPrompt = false
                        }
                    }
                }) { Text("Continue", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary) }
            },
            dismissButton = {
                TextButton(onClick = { showPasswordPrompt = false }) { Text("Cancel") }
            }
        )
    }

    if (showBackupConfirm) {
        val summary = pendingSummary
        AlertDialog(
            onDismissRequest = { showBackupConfirm = false },
            title = { Text("Load this backup?", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Column {
                    pendingLocationName?.let { Text("Location: $it", style = MaterialTheme.typography.titleSmall) }
                    if (summary != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Saved: " + if (summary.exportedAtMillis > 0) formatMillis(summary.exportedAtMillis) else "Unknown",
                            style = MaterialTheme.typography.bodyMedium
                        )
                        Text("Members: ${summary.memberCount}", style = MaterialTheme.typography.bodyMedium)
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "This becomes this phone's data. Nothing else on this phone is kept.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val uri = pendingBackupUri
                    val password = pendingPassword
                    showBackupConfirm = false
                    if (uri != null) {
                        viewModel.setupFromBackup(uri, password) { backupError = it }
                    }
                }) {
                    Text("Load backup", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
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
    Spacer(Modifier.height(4.dp))
}
