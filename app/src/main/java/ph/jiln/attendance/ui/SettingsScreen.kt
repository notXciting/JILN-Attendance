package ph.jiln.attendance.ui

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import ph.jiln.attendance.data.Person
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
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.HelpOutline
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.People
import androidx.compose.material.icons.filled.Place
import androidx.compose.material.icons.filled.QrCodeScanner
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
import androidx.compose.material3.OutlinedTextField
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
    onOpenGatheringTypes: () -> Unit = {},
    onOpenGatherings: () -> Unit = {},
    onOpenBackups: () -> Unit = {},
    onOpenHelp: () -> Unit = {},
    onOpenCare: () -> Unit = {}
) {
    val members by viewModel.members.collectAsState()
    val attendance by viewModel.attendance.collectAsState()
    val gatherings by viewModel.gatherings.collectAsState()
    val locations by viewModel.locations.collectAsState()
    val gatheringTypes by viewModel.gatheringTypes.collectAsState()
    val settingsOrNull by viewModel.settings.collectAsState()
    val settings = settingsOrNull ?: ph.jiln.attendance.data.AppSettings()
    val busy by viewModel.busy.collectAsState()

    var refreshTick by remember { mutableStateOf(0) }
    var duplicatePairs by remember { mutableStateOf<List<Pair<Person, Person>>>(emptyList()) }
    var showDuplicates by remember { mutableStateOf(false) }
    var showRename by remember { mutableStateOf(false) }
    var renameText by remember { mutableStateOf("") }
    var renameError by remember { mutableStateOf<String?>(null) }
    var showReissueCards by remember { mutableStateOf(false) }

    fun loadDuplicates() {
        viewModel.loadDuplicateCandidates { list ->
            duplicatePairs = list
            showDuplicates = true
        }
    }

    var folderAccess by remember { mutableStateOf<FolderAccessState?>(null) }
    LaunchedEffect(settings.folderUriString, refreshTick) {
        folderAccess = if (settings.folderUriString == null) FolderAccessState.NO_FOLDER
        else viewModel.folderAccessState()
    }

    // Only Sundays (gathering dates) that actually have attendance recorded.
    val distinctSundays = remember(attendance, gatherings) {
        val dayByGathering = gatherings.associate { it.uuid to it.dateEpochDay }
        attendance.filter { it.deletedAt == null }
            .mapNotNull { dayByGathering[it.gatheringUuid] }
            .toSet()
            .size
    }
    val activeCount = members.count { !it.isArchived }

    Column(
        Modifier
            .fillMaxSize()
            .verticalScroll(rememberScreenScrollState("settings"))
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Column {
            Text("Settings", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                "Appearance, this phone's data, and backups.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // ---- Appearance -----------------------------------------------------
        SectionLabel("Appearance", Modifier.padding(start = 4.dp, top = 6.dp))
        JilnCard(padding = 0.dp) {
            SettingsRow(
                icon = Icons.Filled.Palette,
                title = "Theme & text size",
                subtitle = settings.appearanceSummary,
                onClick = onOpenAppearance
            )
        }

        // ---- This phone -----------------------------------------------------
        SectionLabel("This phone", Modifier.padding(start = 4.dp, top = 6.dp))
        JilnCard(padding = 0.dp) {
            SettingsRow(
                icon = Icons.Filled.Place,
                title = "Location",
                subtitle = locations.firstOrNull()?.name ?: "Not set up yet",
                onClick = {
                    renameText = locations.firstOrNull()?.name.orEmpty()
                    renameError = null
                    showRename = true
                }
            )
            SettingsRowDivider()
            SettingsRow(
                icon = Icons.Filled.CalendarMonth,
                title = "Gathering types",
                subtitle = "${gatheringTypes.size} type${if (gatheringTypes.size == 1) "" else "s"} · Sunday services, events",
                onClick = onOpenGatheringTypes
            )
            SettingsRowDivider()
            SettingsRow(
                icon = Icons.Filled.CalendarMonth,
                title = "Gatherings",
                subtitle = "${gatherings.size} gathering${if (gatherings.size == 1) "" else "s"}",
                onClick = onOpenGatherings
            )
            SettingsRowDivider()
            SettingsRow(
                icon = Icons.Filled.People,
                title = "Possible duplicates",
                subtitle = "Combine people with the same name or phone",
                onClick = { loadDuplicates() }
            )
        }

        // ---- Door scanner (Scanner 2.0) ---------------------------------------
        SectionLabel("Door scanner", Modifier.padding(start = 4.dp, top = 6.dp))
        JilnCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Sound on check-in", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "Beep when a card is scanned. Inactive, expired or unknown cards get a different tone.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.doorSound,
                    onCheckedChange = { viewModel.setDoorSound(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Vibrate on check-in", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        "A short vibration for each scan, so the door works in a noisy hall.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.doorHaptics,
                    onCheckedChange = { viewModel.setDoorHaptics(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "The scanner keeps the screen awake and remembers whether the torch was on.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            JilnSecondaryButton(
                text = "Retire and reissue all cards",
                icon = Icons.Filled.QrCodeScanner,
                onClick = { showReissueCards = true },
                modifier = Modifier.fillMaxWidth()
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "Emergency action: every printed QR card and sticker stops working, and each active member gets a new card to print.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        // ---- Backup folder --------------------------------------------------
        SectionLabel("Backup", Modifier.padding(start = 4.dp, top = 6.dp))
        JilnCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(
                    icon = Icons.Filled.FolderOpen,
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text("Backup & export folder", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        settings.folderName ?: "No folder selected",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (settings.folderName == null) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.primary
                    )
                }
            }
            if (settings.folderName != null && folderAccess == FolderAccessState.LOST) {
                Spacer(Modifier.height(10.dp))
                StatusBanner(
                    tone = BannerTone.ERROR,
                    title = "Folder access lost",
                    message = "Backups can't be written until you choose the folder again."
                )
            }
            Spacer(Modifier.height(10.dp))
            Text(
                "Backups go to ${settings.folderName ?: "the folder you choose"}/Backups; exports go to ${settings.folderName ?: "it"}/Exports.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(12.dp))
            JilnPrimaryButton(
                text = if (settings.hasFolder) "Change folder" else "Choose folder",
                icon = Icons.Filled.FolderOpen,
                onClick = onChooseFolder,
                modifier = Modifier.fillMaxWidth()
            )
            if (settings.hasFolder) {
                Spacer(Modifier.height(8.dp))
                JilnSecondaryButton(
                    text = "Check folder access",
                    onClick = { refreshTick++; viewModel.checkFolderAccess() },
                    modifier = Modifier.fillMaxWidth()
                )
            }
        }

        // ---- Automatic backup ------------------------------------------------
        JilnCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Auto-backup", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
                    Text(
                        if (settings.autoBackup) frequencyHelpText(settings.autoBackupFrequency)
                        else "Automatic backups are off. You can still back up any time.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(
                    checked = settings.autoBackup,
                    onCheckedChange = { viewModel.setAutoBackup(it) },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                        checkedTrackColor = MaterialTheme.colorScheme.primary
                    )
                )
            }
            Spacer(Modifier.height(12.dp))
            SectionLabel("Frequency")
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (frequency in BackupFrequency.entries) {
                    FilterChip(
                        selected = settings.autoBackupFrequency == frequency,
                        onClick = { viewModel.setAutoBackupFrequency(frequency) },
                        enabled = settings.autoBackup,
                        label = { Text(frequency.label) },
                        shape = RoundedCornerShape(JilnTokens.PillPercent)
                    )
                }
            }
            Spacer(Modifier.height(12.dp))
            SectionLabel("Keep recent backups")
            Spacer(Modifier.height(6.dp))
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                for (count in listOf(3, 5, 10, 20)) {
                    FilterChip(
                        selected = settings.keepBackups == count,
                        onClick = { if (settings.keepBackups != count) viewModel.setKeepBackups(count) },
                        label = { Text(count.toString()) },
                        shape = RoundedCornerShape(JilnTokens.PillPercent)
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
            JilnSecondaryButton(
                text = if (busy) "Backing up…" else "Back up now",
                icon = if (busy) null else Icons.Filled.Backup,
                enabled = !busy && settings.hasFolder,
                onClick = { viewModel.backupNow { refreshTick++ } },
                modifier = Modifier.fillMaxWidth()
            )
            if (!settings.hasFolder) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "Auto-backup and export need a folder first. Your data stays safely on this device until then.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // ---- Backups page (restore, recent backups, share, password) ---------
        JilnCard(padding = 0.dp) {
            SettingsRow(
                icon = Icons.Filled.Restore,
                title = "Backups & restore",
                subtitle = "Restore, recent backups, share latest, password",
                onClick = onOpenBackups
            )
        }
        // ---- Care & help (5.0) ------------------------------------------------
        SectionLabel("Care & help", Modifier.padding(start = 4.dp, top = 6.dp))
        JilnCard(padding = 0.dp) {
            SettingsRow(
                icon = Icons.Filled.Favorite,
                title = "Care queue",
                subtitle = "People to follow up with, from attendance history",
                onClick = onOpenCare
            )
            SettingsRowDivider()
            SettingsRow(
                icon = Icons.Filled.HelpOutline,
                title = "Help & guides",
                subtitle = "How-to guides for every part of the app",
                onClick = onOpenHelp
            )
        }
        // ---- About -----------------------------------------------------------
        SectionLabel("About", Modifier.padding(start = 4.dp, top = 6.dp))
        JilnCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(
                    icon = Icons.Filled.Info,
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(12.dp))
                Text("Your data on this device", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.height(6.dp))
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
        JilnCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconTile(
                    icon = Icons.Filled.Lock,
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    tint = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(12.dp))
                Text("Private & offline", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            }
            Spacer(Modifier.height(8.dp))
            Text(
                "JILN Attendance works completely offline. It has no internet permission, no accounts, no ads and no tracking. " +
                    "Member data is stored only on this device, plus the plain-text JSON backups and exported DOCX files in the folder you choose. " +
                    "Backup files are not encrypted — keep your chosen folder in a safe place.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        JilnCard(horizontalAlignment = Alignment.CenterHorizontally) {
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
            Text("JILN Attendance", style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurface)
            Text(
                "Version ${ph.jiln.attendance.BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodySmall.tabular(),
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Developed by notXciting · Sunday attendance, 100% offline.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center
            )
        }
        Spacer(Modifier.height(8.dp))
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

    if (showRename) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showRename = false },
            title = { Text("Rename location", color = MaterialTheme.colorScheme.primary) },
            text = {
                Column {
                    Text("This name appears on sheets, reports and file names.")
                    Spacer(Modifier.height(10.dp))
                    OutlinedTextField(
                        value = renameText,
                        onValueChange = {
                            renameText = it
                            renameError = null
                        },
                        label = { Text("Location name") },
                        singleLine = true,
                        isError = renameError != null,
                        supportingText = {
                            renameError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                        },
                        shape = RoundedCornerShape(14.dp)
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    val error = ph.jiln.attendance.data.SetupRules.locationNameError(renameText)
                    if (error != null) {
                        renameError = error
                    } else {
                        showRename = false
                        viewModel.renameLocation(renameText)
                    }
                }) { Text("Save", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showRename = false }) { Text("Cancel") }
            }
        )
    }

    if (showReissueCards) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { showReissueCards = false },
            title = { Text("Retire and reissue all cards?", color = MaterialTheme.colorScheme.primary) },
            text = {
                Text(
                    "Every printed QR card and sticker stops working right away. " +
                        "Each active member gets a new card that you print again. " +
                        "Use this only if the old cards were lost or misused."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showReissueCards = false
                    viewModel.retireAndReissueQrCards { refreshTick++ }
                }) { Text("Reissue all cards", fontWeight = FontWeight.Bold) }
            },
            dismissButton = {
                TextButton(onClick = { showReissueCards = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
internal fun SettingsCard(content: @Composable () -> Unit) {
    JilnCard { content() }
}

@Composable
internal fun CardIcon(icon: ImageVector) {
    IconTile(icon)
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
