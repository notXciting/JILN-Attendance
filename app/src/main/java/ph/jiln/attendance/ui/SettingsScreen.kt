package ph.jiln.attendance.ui

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import ph.jiln.attendance.data.Person
import ph.jiln.attendance.data.SyncSummary
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Backup
import androidx.compose.material.icons.filled.CalendarMonth
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ph.jiln.attendance.R
import ph.jiln.attendance.data.BackupFileInfo
import ph.jiln.attendance.data.BackupFrequency
import ph.jiln.attendance.data.BackupSummary
import ph.jiln.attendance.data.DateUtils
import ph.jiln.attendance.data.FolderAccessState
import java.time.Instant
import java.time.YearMonth
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: AppViewModel,
    onChooseFolder: () -> Unit,
    onOpenAppearance: () -> Unit = {},
    onOpenLocations: () -> Unit = {},
    onOpenGatheringTypes: () -> Unit = {},
    onOpenGatherings: () -> Unit = {}
) {
    val members by viewModel.members.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    val gatherings by viewModel.gatherings.collectAsState()
    val locations by viewModel.locations.collectAsState()
    val gatheringTypes by viewModel.gatheringTypes.collectAsState()
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: ph.jiln.attendance.data.AppSettings()
    val busy by viewModel.busy.collectAsState()

    var backups by remember { mutableStateOf<List<BackupFileInfo>>(emptyList()) }
    var pendingRestoreUri by remember { mutableStateOf<Uri?>(null) }
    var pendingSummary by remember { mutableStateOf<BackupSummary?>(null) }
    var restoreName by remember { mutableStateOf("") }
    var showRestoreConfirm by remember { mutableStateOf(false) }
    var refreshTick by remember { mutableStateOf(0) }
    val context = LocalContext.current
    var pendingSyncUri by remember { mutableStateOf<Uri?>(null) }
    var pendingSyncSummary by remember { mutableStateOf<SyncSummary?>(null) }
    var showSyncConfirm by remember { mutableStateOf(false) }
    var duplicatePairs by remember { mutableStateOf<List<Pair<Person, Person>>>(emptyList()) }
    var showDuplicates by remember { mutableStateOf(false) }

    val syncImportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingSyncUri = uri
            viewModel.summarizeSyncImport(uri) { summary ->
                if (summary != null) {
                    pendingSyncSummary = summary
                    showSyncConfirm = true
                }
            }
        }
    }

    fun sendSyncFile() {
        viewModel.prepareSyncShare { file, _ ->
            if (file != null) {
                runCatching {
                    val contentUri = FileProvider.getUriForFile(
                        context, "${context.packageName}.fileprovider", file
                    )
                    val intent = Intent(Intent.ACTION_SEND).apply {
                        type = "application/json"
                        putExtra(Intent.EXTRA_STREAM, contentUri)
                        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    }
                    context.startActivity(Intent.createChooser(intent, "Send sync file"))
                }
            }
        }
    }

    fun loadDuplicates() {
        viewModel.loadDuplicateCandidates { list ->
            duplicatePairs = list
            showDuplicates = true
        }
    }
    val deviceRole = settings.deviceRole ?: "MAIN"

    val restoreLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        if (uri != null) {
            pendingRestoreUri = uri
            restoreName = uri.lastPathSegment?.substringAfterLast('/') ?: "Selected backup"
            // Load summary asynchronously through the ViewModel surface.
            viewModel.summarizePendingRestore(uri) { summary ->
                pendingSummary = summary
                showRestoreConfirm = true
            }
        }
    }

    LaunchedEffect(settings.folderUriString, settings.lastBackupAt, settings.keepBackups, refreshTick) {
        val uri = settings.folderUriString
        backups = if (uri == null) emptyList() else viewModel.listBackups(uri)
    }
    var folderAccess by remember { mutableStateOf<FolderAccessState?>(null) }
    LaunchedEffect(settings.folderUriString, refreshTick) {
        folderAccess = if (settings.folderUriString == null) FolderAccessState.NO_FOLDER
        else viewModel.folderAccessState()
    }

    val distinctSundays = remember(gatherings) { gatherings.map { it.dateEpochDay }.toSet().size }
    val activeCount = members.count { !it.isArchived }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Column {
            Text("Settings", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.primary)
            Text(
                "Backup folder, restore, and app information.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // Appearance card
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardIcon(Icons.Filled.Palette)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Appearance", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        settings.appearanceSummary,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Theme, text size, UI size and accent color. Changes apply right away.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = onOpenAppearance,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text("Customize appearance", fontWeight = FontWeight.Bold)
            }
        }

        // Locations card
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardIcon(Icons.Filled.FolderOpen)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Locations", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        if (locations.isEmpty()) "No locations yet" else locations.joinToString(" · ") { it.name },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Main church and extension services (Topas Sogod, Sto. Domingo, Dolorosa). Each location has its own gatherings.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = onOpenLocations,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                shape = RoundedCornerShape(14.dp)
            ) { Text("Manage locations", fontWeight = FontWeight.Bold) }
        }

        // Gathering types + gatherings cards
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardIcon(Icons.Filled.CalendarMonth)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Gatherings & types", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "${gatheringTypes.size} types · ${gatherings.size} gatherings",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Sunday services, prayer meetings, tithers night, anniversary, Christmas party and other events. Several gatherings can share one day.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = onOpenGatheringTypes,
                    modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Gathering types", fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = onOpenGatherings,
                    modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Gatherings", fontWeight = FontWeight.Bold) }
            }
        }

        // Sync & devices card (Phase 4)
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardIcon(Icons.Filled.Refresh)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Sync & devices", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        if (deviceRole == "TEAM") {
                            val locName = locations.firstOrNull { it.uuid == settings.assignedLocationUuid }?.name ?: "No location assigned"
                            "Team phone · $locName" + if (!settings.teamBaselineLoaded) " · needs main data" else ""
                        } else "Main phone · master records",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectableChip("Main phone", selected = deviceRole != "TEAM") { viewModel.setDeviceRole("MAIN") }
                SelectableChip("Team phone", selected = deviceRole == "TEAM") { viewModel.setDeviceRole("TEAM") }
            }
            if (deviceRole == "TEAM") {
                Spacer(Modifier.height(8.dp))
                Text("Assigned location", style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary)
                HorizontalChipRow {
                    for (loc in locations) {
                        SelectableChip(loc.name, selected = settings.assignedLocationUuid == loc.uuid) {
                            viewModel.setAssignedLocation(loc.uuid)
                        }
                    }
                }
                if (!settings.teamBaselineLoaded) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "Load the main phone's data before taking attendance. Send any unsent changes first if this phone was reset.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "No internet is used. Send the file with Quick Share/Bluetooth, then import it on the other phone. Importing merges and never wipes data.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = { sendSyncFile() },
                    modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Send sync file", fontWeight = FontWeight.Bold) }
                OutlinedButton(
                    onClick = { syncImportLauncher.launch(arrayOf("application/json", "text/plain", "*/*")) },
                    modifier = Modifier.weight(1f).heightIn(min = 50.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Import sync file", fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.height(8.dp))
            OutlinedButton(
                onClick = { loadDuplicates() },
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                shape = RoundedCornerShape(14.dp)
            ) { Text("Review possible duplicate people", fontWeight = FontWeight.Bold) }
        }

        // Backup folder card
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardIcon(Icons.Filled.FolderOpen)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Backup & export folder", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        settings.folderName ?: "No folder selected",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (settings.folderName == null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            if (settings.folderName != null) {
                Text(
                    "Backups: ${settings.folderName}/Backups",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    "Exports: ${settings.folderName}/Exports",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (folderAccess == FolderAccessState.LOST) {
                    Spacer(Modifier.height(10.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.errorContainer)
                            .padding(12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Filled.FolderOpen, contentDescription = null,
                            tint = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(Modifier.width(8.dp))
                        Column {
                            Text(
                                "Folder access lost",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                            Text(
                                "Backups can't be written until you choose the folder again.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            } else {
                Text(
                    "Backups and exports are kept in separate Backups and Exports subfolders inside the folder you choose.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Spacer(Modifier.height(6.dp))
            Text(
                backupStatusText(
                    settings.lastBackupAt, settings.lastBackupFileName, settings.hasFolder,
                    settings.autoBackupFrequency.label, settings.autoBackup
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))
            Button(
                onClick = onChooseFolder,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.primary)
            ) {
                Icon(Icons.Filled.FolderOpen, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text(if (settings.hasFolder) "Change folder" else "Choose folder", fontWeight = FontWeight.Bold)
            }
            if (settings.hasFolder) {
                Spacer(Modifier.height(8.dp))
                OutlinedButton(
                    onClick = { refreshTick++; viewModel.checkFolderAccess() },
                    modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp),
                    shape = RoundedCornerShape(14.dp)
                ) { Text("Check folder", fontWeight = FontWeight.Bold) }
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Auto-backup", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        if (settings.autoBackup) frequencyHelpText(settings.autoBackupFrequency)
                        else "Automatic backups are off. You can still tap Back up now any time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.autoBackup,
                    onCheckedChange = { viewModel.setAutoBackup(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Color.White,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
            Spacer(Modifier.height(12.dp))
            Text("Frequency", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (frequency in BackupFrequency.entries) {
                    FilterChip(
                        selected = settings.autoBackupFrequency == frequency,
                        onClick = { viewModel.setAutoBackupFrequency(frequency) },
                        enabled = settings.autoBackup,
                        label = { Text(frequency.label) },
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }
            Spacer(Modifier.height(14.dp))
            Text("Keep recent backups", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (count in listOf(3, 5, 10, 20)) {
                    FilterChip(
                        selected = settings.keepBackups == count,
                        onClick = { if (settings.keepBackups != count) viewModel.setKeepBackups(count) },
                        label = { Text(count.toString()) },
                        shape = RoundedCornerShape(12.dp)
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                "Older backup files in the Backups folder are deleted automatically. Exported sheets are never deleted.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = { viewModel.backupNow { refreshTick++ } },
                enabled = !busy && settings.hasFolder,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (busy) {
                    CircularProgressIndicator(Modifier.size(20.dp), color = MaterialTheme.colorScheme.primary, strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("Backing up…", fontWeight = FontWeight.Bold)
                } else {
                    Icon(Icons.Filled.Backup, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Back up now", fontWeight = FontWeight.Bold)
                }
            }
            if (!settings.hasFolder) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Auto-backup and export need a folder first. Your data stays safely on this device until then.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Restore card
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardIcon(Icons.Filled.Restore)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Restore", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Replace all current data from a backup file.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            OutlinedButton(
                onClick = {
                    restoreLauncher.launch(arrayOf("application/json", "text/plain", "*/*"))
                },
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Icon(Icons.Filled.Restore, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Restore from a backup file…", fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Recent backups", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface, modifier = Modifier.weight(1f))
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
            } else if (backups.isEmpty()) {
                if (folderAccess == FolderAccessState.LOST) {
                    Text(
                        "Backups can't be listed: folder access was lost. Choose the folder again above.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    Text("No backups yet in this folder.", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            } else {
                for (backup in backups.take(8)) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(12.dp))
                            .clickable {
                                pendingRestoreUri = backup.uri
                                restoreName = backup.name
                                viewModel.summarizePendingRestore(backup.uri) { summary ->
                                    pendingSummary = summary
                                    showRestoreConfirm = true
                                }
                            }
                            .padding(vertical = 8.dp, horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Filled.Backup, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(backup.name, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface, fontWeight = FontWeight.SemiBold, maxLines = 1)
                            Text(
                                "${formatMillis(backup.lastModified)} · ${formatSize(backup.size)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Text("Restore", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }

        // Data summary
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardIcon(Icons.Filled.Info)
                Spacer(Modifier.width(12.dp))
                Text("Your data on this device", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.height(10.dp))
            InfoRow("Members", "${members.size} total · $activeCount active · ${members.size - activeCount} archived")
            InfoRow("Attendance records", attendance.size.toString())
            InfoRow("Sundays covered", distinctSundays.toString())
            InfoRow("Current month", DateUtils.formatMonthYear(YearMonth.now()))
            val nextSunday = run {
                var d = java.time.LocalDate.now()
                while (d.dayOfWeek != java.time.DayOfWeek.SUNDAY) d = d.plusDays(1)
                d
            }
            InfoRow("Next Sunday", DateUtils.formatDisplay(nextSunday))
        }

        // Privacy
        SettingsCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                CardIcon(Icons.Filled.Lock)
                Spacer(Modifier.width(12.dp))
                Text("Private & offline", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "JILN Attendance works completely offline. It has no internet permission, no accounts, no ads and no tracking. " +
                    "Member data is stored only on this device, plus the plain-text JSON backups and exported DOCX files in the folder you choose. " +
                    "Backup files are not encrypted — keep your chosen folder in a safe place.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // About
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(MaterialTheme.colorScheme.surface)
                .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
                .padding(20.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(R.drawable.logo_header),
                contentDescription = "Jesus Is Lord Church Nabua",
                modifier = Modifier.fillMaxWidth().height(52.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(Color.White)
                    .padding(6.dp),
                contentScale = ContentScale.Fit
            )
            Spacer(Modifier.height(10.dp))
            Text("JILN Attendance", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            Text("Version ${ph.jiln.attendance.BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                "Developed by Jee",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
            Text(
                "Sunday service attendance, 100% offline.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
    }

    if (showRestoreConfirm) {
        val summary = pendingSummary
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showRestoreConfirm = false },
            title = { Text("Restore this backup?", color = MaterialTheme.colorScheme.primary) },
            text = {
                Column {
                    Text(restoreName, fontWeight = FontWeight.Bold, color = MaterialTheme.colorScheme.onSurface)
                    Spacer(Modifier.height(8.dp))
                    if (summary != null) {
                        Text("Members: ${summary.memberCount} (${summary.archivedCount} archived)")
                        Text("Attendance records: ${summary.attendanceCount}")
                        if (summary.exportedAtMillis > 0) {
                            Text("Saved: ${formatMillis(summary.exportedAtMillis)}")
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                    Text("This replaces ALL current members and attendance on this device. A safety backup of your current data will be saved first when a folder is selected. Appearance and backup settings saved in the backup file will also be applied.")
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showRestoreConfirm = false
                    pendingRestoreUri?.let { uri ->
                        viewModel.restoreFromUri(uri) { refreshTick++ }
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

    if (showSyncConfirm && pendingSyncSummary != null) {
        val summary = pendingSyncSummary!!
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showSyncConfirm = false },
            title = { Text("Apply sync import?", color = MaterialTheme.colorScheme.primary) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(summary.describe(), style = MaterialTheme.typography.bodyMedium)
                    if (!settings.hasFolder) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "No backup folder is set, so no safety backup will be written before importing. Continue anyway?",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    if (summary.requiresBaselineRefresh) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "This refreshes this team phone from the main snapshot. Send unsent changes first if needed — a safety backup is written when a folder is selected.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    showSyncConfirm = false
                    pendingSyncUri?.let { uri ->
                        viewModel.applySyncImport(uri) { }
                    }
                }) {
                    Text(
                        if (settings.hasFolder) "Apply import" else "Apply without backup",
                        fontWeight = FontWeight.Bold,
                        color = if (settings.hasFolder) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.error
                    )
                }
            },
            dismissButton = {
                TextButton(onClick = { showSyncConfirm = false }) { Text("Cancel") }
            }
        )
    }

    if (showDuplicates) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showDuplicates = false },
            title = { Text("Possible duplicate people", color = MaterialTheme.colorScheme.primary) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (duplicatePairs.isEmpty()) {
                        Text("No likely duplicate people found.")
                    } else {
                        Text(
                            "Review and confirm before combining. Combining keeps attendance history and both QR cards.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(8.dp))
                        duplicatePairs.take(20).forEach { (a, b) ->
                            Column(
                                modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp)
                            ) {
                                Text("${a.name}  ↔  ${b.name}", fontWeight = FontWeight.Bold)
                                Text(
                                    listOfNotNull(
                                        a.phone.takeIf { it.isNotBlank() },
                                        b.phone.takeIf { it.isNotBlank() },
                                        a.birthdateEpochDay?.let { DateUtils.formatSheetBirthdate(DateUtils.fromEpochDay(it)) }
                                    ).distinct().joinToString(" · "),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(4.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.combinePeople(a.uuid, b.uuid) { loadDuplicates() }
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp)
                                    ) { Text("Keep ${a.name.take(12)}", maxLines = 1) }
                                    OutlinedButton(
                                        onClick = {
                                            viewModel.combinePeople(b.uuid, a.uuid) { loadDuplicates() }
                                        },
                                        modifier = Modifier.weight(1f),
                                        shape = RoundedCornerShape(12.dp)
                                    ) { Text("Keep ${b.name.take(12)}", maxLines = 1) }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showDuplicates = false }) { Text("Close", fontWeight = FontWeight.Bold) }
            }
        )
    }
}

@Composable
internal fun SettingsCard(content: @Composable () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(22.dp))
            .background(MaterialTheme.colorScheme.surface)
            .border(1.dp, MaterialTheme.colorScheme.outline.copy(alpha = 0.55f), RoundedCornerShape(22.dp))
            .padding(18.dp)
    ) {
        content()
    }
}

@Composable
internal fun CardIcon(icon: ImageVector) {
    Box(
        modifier = Modifier.size(46.dp).clip(RoundedCornerShape(14.dp)).background(MaterialTheme.colorScheme.surfaceVariant),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
    }
}

fun frequencyHelpText(frequency: BackupFrequency): String = when (frequency) {
    BackupFrequency.EVERY_CHANGE ->
        "Saves a backup a few seconds after every change, and when you leave the app."
    BackupFrequency.DAILY ->
        "Saves once a day, the first time you open the app each day (or when you leave it with changes)."
    BackupFrequency.WEEKLY ->
        "Saves once a week, the first time you open the app after 7 days since the last backup."
}

fun formatMillis(millis: Long): String {
    if (millis <= 0) return "—"
    val fmt = DateTimeFormatter.ofPattern("MMM d, yyyy · h:mm a", Locale.US)
    return Instant.ofEpochMilli(millis).atZone(ZoneId.systemDefault()).format(fmt)
}

fun formatSize(bytes: Long): String = when {
    bytes < 1024 -> "$bytes B"
    bytes < 1024 * 1024 -> "${bytes / 1024} KB"
    else -> String.format(Locale.US, "%.1f MB", bytes / (1024.0 * 1024.0))
}
