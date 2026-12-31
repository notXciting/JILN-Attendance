package ph.jiln.attendance.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import kotlinx.coroutines.launch
import ph.jiln.attendance.data.BackupFileInfo
import ph.jiln.attendance.data.BackupSummary
import ph.jiln.attendance.data.FolderAccessState
import ph.jiln.attendance.data.PassphraseGenerator
import ph.jiln.attendance.data.PasswordStrength
import ph.jiln.attendance.data.PasswordStrengthRules

/**
 * Separate "Backups" page: restore from a file, recent backups, sharing the
 * latest backup, and the optional backup password. Restoring always asks for
 * confirmation and the repository saves a safety backup of current data
 * before replacing anything (the file being restored is never deleted).
 */
@Composable
fun BackupsScreen(
    viewModel: AppViewModel,
    onBack: () -> Unit,
    onChooseFolder: () -> Unit,
    openPasswordDialog: Boolean = false
) {
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: ph.jiln.attendance.data.AppSettings()
    val busy by viewModel.busy.collectAsState()
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var backups by remember { mutableStateOf<List<BackupFileInfo>>(emptyList()) }
    var refreshTick by remember { mutableIntStateOf(0) }
    var folderAccess by remember { mutableStateOf<FolderAccessState?>(null) }
    var shareMessage by remember { mutableStateOf<String?>(null) }

    var pendingUri by remember { mutableStateOf<Uri?>(null) }
    var pendingName by remember { mutableStateOf("") }
    var pendingPassword by remember { mutableStateOf<String?>(null) }
    var pendingSummary by remember { mutableStateOf<BackupSummary?>(null) }
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var restoreProblem by remember { mutableStateOf<String?>(null) }

    var showPasswordPrompt by remember { mutableStateOf(false) }
    var promptPassword by remember { mutableStateOf("") }
    var promptError by remember { mutableStateOf<String?>(null) }

    // Opened straight away when arriving from "Change password" on the
    // "Backup password kept" notice.
    var showSetPassword by remember { mutableStateOf(openPasswordDialog) }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var passwordDialogError by remember { mutableStateOf<String?>(null) }

    LaunchedEffect(settings.folderUriString, settings.lastBackupAt, settings.keepBackups, refreshTick) {
        val uri = settings.folderUriString
        backups = if (uri == null) emptyList() else viewModel.listBackups(uri)
    }
    LaunchedEffect(settings.folderUriString, refreshTick) {
        folderAccess = if (settings.folderUriString == null) FolderAccessState.NO_FOLDER
        else viewModel.folderAccessState()
    }

    fun beginRestore(uri: Uri, name: String) {
        restoreProblem = null
        scope.launch {
            val encrypted = viewModel.backupIsEncrypted(uri)
            if (encrypted) {
                pendingUri = uri
                pendingName = name
                promptPassword = ""
                promptError = null
                showPasswordPrompt = true
            } else {
                val (summary, error) = viewModel.summarizeBackupOrError(uri, null)
                if (summary == null) {
                    restoreProblem = error ?: "Could not read this backup."
                } else {
                    pendingUri = uri
                    pendingName = name
                    pendingPassword = null
                    pendingSummary = summary
                    showRestoreConfirm = true
                }
            }
        }
    }

    fun shareLatest() {
        scope.launch {
            val file = viewModel.latestBackupFile()
            if (file == null) {
                shareMessage = "No backup to share yet. Tap Back up now in Settings first."
            } else {
                runCatching {
                    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/json"
                        putExtra(Intent.EXTRA_STREAM, uri)
                        putExtra(Intent.EXTRA_SUBJECT, file.name)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, "Share latest backup"))
                }.onFailure { shareMessage = it.message ?: "Could not share the backup." }
            }
        }
    }

    val restoreLauncher = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val name = uri.lastPathSegment?.substringAfterLast('/')?.substringAfterLast(':') ?: "Selected backup"
            beginRestore(uri, name)
        }
    }

    Column(Modifier.fillMaxSize()) {
        ScreenTopBar(title = "Backups", onBack = onBack)
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScreenScrollState("backups"))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            JilnCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(
                        icon = Icons.Filled.Share,
                        container = MaterialTheme.colorScheme.surfaceVariant,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Share latest backup", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "Send the newest backup file to another phone or person with the phone's share menu.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                shareMessage?.let { message ->
                    Spacer(Modifier.height(8.dp))
                    StatusBanner(tone = BannerTone.INFO, title = message)
                }
                Spacer(Modifier.height(10.dp))
                JilnSecondaryButton(
                    text = "Share latest backup",
                    icon = Icons.Filled.Share,
                    enabled = !busy && backups.isNotEmpty(),
                    onClick = { shareLatest() },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            JilnCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(
                        icon = Icons.Filled.Restore,
                        container = MaterialTheme.colorScheme.surfaceVariant,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Restore", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "Replace all current data from a backup file. You will be asked to confirm, and a safety backup of your current data is saved first when a folder is selected.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                restoreProblem?.let { problem ->
                    Spacer(Modifier.height(8.dp))
                    StatusBanner(tone = BannerTone.ERROR, title = "Could not use this backup", message = problem)
                }
                Spacer(Modifier.height(10.dp))
                JilnSecondaryButton(
                    text = "Restore from a backup file",
                    icon = Icons.Filled.Restore,
                    enabled = !busy,
                    onClick = { restoreLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    modifier = Modifier.fillMaxWidth()
                )
            }

            JilnCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    SectionLabel("Recent backups", modifier = Modifier.weight(1f))
                    IconButton(onClick = { refreshTick++ }) {
                        Icon(Icons.Filled.Refresh, contentDescription = "Refresh backup list", tint = MaterialTheme.colorScheme.primary)
                    }
                }
                if (!settings.hasFolder) {
                    Text(
                        "Choose a backup folder to see recent backups here. You can still restore from any file using the button above.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    JilnSecondaryButton(
                        text = "Choose folder",
                        icon = Icons.Filled.FolderOpen,
                        onClick = onChooseFolder,
                        modifier = Modifier.fillMaxWidth()
                    )
                } else if (backups.isEmpty()) {
                    if (folderAccess == FolderAccessState.LOST) {
                        StatusBanner(
                            tone = BannerTone.ERROR,
                            title = "Folder access lost",
                            message = "Backups can't be listed. Choose the folder again in Settings."
                        )
                    } else {
                        Text(
                            "No backups yet in this folder.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                } else {
                    for (backup in backups) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(JilnTokens.Radius.md))
                                .clickable(enabled = !busy) { beginRestore(backup.uri, backup.name) }
                                .padding(vertical = 10.dp, horizontal = 4.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Backup, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(backup.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                Text(
                                    "${formatMillis(backup.lastModified)} · ${formatSize(backup.size)}",
                                    style = MaterialTheme.typography.bodySmall.tabular(),
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Text("Restore", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                        }
                    }
                }
            }

            JilnCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconTile(
                        icon = Icons.Filled.Lock,
                        container = MaterialTheme.colorScheme.surfaceVariant,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Password protection", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            if (settings.backupPassword != null) {
                                "Password is set. New backups — including automatic ones — are encrypted with it and stored securely on this phone. Older backups still need the password they were made with."
                            } else {
                                "No password is set. Backups are saved as plain JSON. Set a password to encrypt new backups."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    if (settings.backupPassword != null) {
                        Spacer(Modifier.width(8.dp))
                        Text(
                            "Set",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer,
                            modifier = Modifier
                                .clip(RoundedCornerShape(JilnTokens.PillPercent))
                                .background(MaterialTheme.colorScheme.primaryContainer)
                                .padding(horizontal = 10.dp, vertical = 4.dp)
                        )
                    }
                }
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    JilnSecondaryButton(
                        text = if (settings.backupPassword != null) "Change password" else "Set password",
                        icon = Icons.Filled.Lock,
                        onClick = {
                            newPassword = ""
                            confirmPassword = ""
                            passwordDialogError = null
                            showSetPassword = true
                        },
                        modifier = Modifier.weight(1f)
                    )
                    if (settings.backupPassword != null) {
                        JilnSecondaryButton(
                            text = "Remove",
                            onClick = { viewModel.setBackupPassword(null) { refreshTick++ } },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))
        }
    }

    if (showPasswordPrompt) {
        AlertDialog(
            onDismissRequest = { showPasswordPrompt = false },
            title = { Text("Password-protected backup", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Column {
                    Text("Enter the password used when this backup was created.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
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
                    val uri = pendingUri ?: return@TextButton
                    scope.launch {
                        val (summary, error) = viewModel.summarizeBackupOrError(uri, promptPassword)
                        if (summary == null) {
                            promptError = error ?: "That password is not correct for this backup."
                        } else {
                            pendingPassword = promptPassword
                            pendingSummary = summary
                            showPasswordPrompt = false
                            showRestoreConfirm = true
                        }
                    }
                }) { Text("Continue", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showPasswordPrompt = false }) { Text("Cancel") }
            }
        )
    }

    if (showRestoreConfirm) {
        val summary = pendingSummary
        AlertDialog(
            onDismissRequest = { showRestoreConfirm = false },
            title = { Text("Restore this backup?", style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface) },
            text = {
                Column {
                    Text(pendingName, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    if (summary != null) {
                        Text("Members: ${summary.memberCount} (${summary.archivedCount} archived)")
                        Text("Attendance records: ${summary.attendanceCount}")
                        if (summary.exportedAtMillis > 0) {
                            Text("Saved: ${formatMillis(summary.exportedAtMillis)}")
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    Text("This replaces ALL current members and attendance on this device. A safety backup of your current data is saved first when a folder is selected. The backup file you are restoring is kept. Appearance and backup settings saved in the backup file will also be applied.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showRestoreConfirm = false
                    pendingUri?.let { uri ->
                        viewModel.restoreFromUri(uri, pendingPassword) { refreshTick++ }
                    }
                }) {
                    Text("Restore", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                }
            },
            dismissButton = {
                TextButton(onClick = { showRestoreConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showSetPassword) {
        AlertDialog(
            onDismissRequest = { showSetPassword = false },
            title = {
                Text(
                    if (settings.backupPassword != null) "Change backup password" else "Set backup password",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
            },
            text = {
                Column {
                    StatusBanner(
                        tone = BannerTone.WARNING,
                        title = "A forgotten password cannot be recovered",
                        message = if (settings.backupPassword != null) {
                            "New backups will be encrypted with the new password. Backups created before the change still need the old password to restore — keep both somewhere safe."
                        } else {
                            "New backups will be encrypted with this password. Without it, encrypted backups cannot be restored — keep it somewhere safe. Backups created before this stay plain and still restore."
                        }
                    )
                    Spacer(Modifier.height(10.dp))
                    JilnTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it; passwordDialogError = null },
                        label = "New password",
                        isError = passwordDialogError != null,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation()
                    )
                    if (newPassword.isNotEmpty()) {
                        val strength = PasswordStrengthRules.of(newPassword)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "Strength: ${strength.label}",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (strength == PasswordStrength.TOO_SHORT || strength == PasswordStrength.WEAK)
                                MaterialTheme.colorScheme.error
                            else MaterialTheme.colorScheme.primary
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    JilnTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it; passwordDialogError = null },
                        label = "Repeat password",
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation()
                    )
                    Spacer(Modifier.height(4.dp))
                    TextButton(onClick = {
                        val suggestion = PassphraseGenerator.generate(words = 5)
                        newPassword = suggestion
                        confirmPassword = suggestion
                        passwordDialogError = null
                    }) {
                        Text("Suggest a strong passphrase")
                    }
                    Text(
                        "Made on this phone from a word list — five words, easy to write down. Copy both fields somewhere safe.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    if (passwordDialogError != null) {
                        Spacer(Modifier.height(6.dp))
                        Text(passwordDialogError!!, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    when {
                        newPassword.length < PasswordStrengthRules.MIN_LENGTH ->
                            passwordDialogError = "Use at least ${PasswordStrengthRules.MIN_LENGTH} characters."
                        newPassword != confirmPassword -> passwordDialogError = "The passwords do not match."
                        else -> {
                            showSetPassword = false
                            viewModel.setBackupPassword(newPassword) { refreshTick++ }
                        }
                    }
                }) { Text("Save", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showSetPassword = false }) { Text("Cancel") }
            }
        )
    }
}
